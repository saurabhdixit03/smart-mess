package com.smartmess.backend.service.impl;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.dto.request.AppSumoWebhookRequest;
import com.smartmess.backend.entity.AppSumoLicenseEvent;
import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseEventProcessingStatus;
import com.smartmess.backend.enums.LicenseEventType;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.exception.AppSumoAuthenticationException;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoLicenseEventRepository;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.AppSumoUnmatchedLicenseKeyRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseReconciliationService;
import com.smartmess.backend.service.AppSumoSignatureVerifier;
import com.smartmess.backend.service.AppSumoWebhookService;
import com.smartmess.backend.service.LicenseRevocationService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Processes AppSumo webhook deliveries.
 *
 * <p>Every delivery is handled in one transaction. The event is
 * recorded and the licence state is changed together, so a failure
 * never leaves a half applied state behind.
 *
 * <p>Two independent mechanisms protect against a duplicated
 * delivery:
 *
 * <ul>
 *   <li>The fingerprint of the exact raw body is checked before
 *       anything is written. AppSumo retransmits a webhook byte for
 *       byte, so a retry produces an identical fingerprint. This
 *       works for an event that is not yet linked to a key record,
 *       which a key scoped constraint cannot do.</li>
 *   <li>The unique constraint over the fingerprint makes a
 *       concurrent duplicate fail on insert, so two simultaneous
 *       deliveries of the same body cannot both be applied.</li>
 * </ul>
 *
 * <p>Event ordering is applied per individual license key. The
 * watermark on the key record holds the created_at of the last
 * applied event and its priority, which breaks ties. The watermark
 * is read under a pessimistic write lock, so two concurrent
 * deliveries for the same key cannot both advance it.
 *
 * <p>The event_timestamp and the webhook timestamp are never used
 * for ordering. Both change on every retry.
 */
@Service
public class AppSumoWebhookServiceImpl
        implements AppSumoWebhookService {

    private static final int MAX_BODY_BYTES = 1_048_576;

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoWebhookServiceImpl.class
            );

    private final AppSumoSignatureVerifier signatureVerifier;

    private final AppSumoLicenseEventRepository eventRepository;

    private final AppSumoLicenseKeyRepository keyRepository;

    private final AppSumoUnmatchedLicenseKeyRepository unmatchedKeyRepository;

    private final MessLicenseRepository licenseRepository;

    private final AppSumoLicenseKeyCipher cipher;

    private final AppSumoLicenseReconciliationService reconciliationService;

    private final LicenseRevocationService revocationService;

    private final ObjectMapper objectMapper;

    private final Clock clock;

    public AppSumoWebhookServiceImpl(
            AppSumoSignatureVerifier signatureVerifier,
            AppSumoLicenseEventRepository eventRepository,
            AppSumoLicenseKeyRepository keyRepository,
            AppSumoUnmatchedLicenseKeyRepository unmatchedKeyRepository,
            MessLicenseRepository licenseRepository,
            AppSumoLicenseKeyCipher cipher,
            AppSumoLicenseReconciliationService reconciliationService,
            LicenseRevocationService revocationService,
            ObjectMapper objectMapper,
            Clock clock) {

        this.signatureVerifier = signatureVerifier;
        this.eventRepository = eventRepository;
        this.keyRepository = keyRepository;
        this.unmatchedKeyRepository = unmatchedKeyRepository;
        this.licenseRepository = licenseRepository;
        this.cipher = cipher;
        this.reconciliationService = reconciliationService;
        this.revocationService = revocationService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional
    public WebhookOutcome handleWebhook(
            byte[] rawBody,
            String timestamp,
            String signature) {

        if (rawBody == null || rawBody.length > MAX_BODY_BYTES) {
            throw new BusinessException(
                    "The AppSumo webhook body is missing or too large."
            );
        }

        /*
         * The signature is verified against the exact raw bytes,
         * before the payload is parsed. An invalid signature is
         * rejected without any database write.
         */
        if (!signatureVerifier.verify(
                rawBody,
                timestamp,
                signature
        )) {
            throw new AppSumoAuthenticationException(
                    "Invalid AppSumo webhook signature."
            );
        }

        AppSumoWebhookRequest payload = parsePayload(rawBody);

        LicenseEventType eventType = resolveEventType(payload);

        requireEventFields(payload, eventType);

        String fingerprint = fingerprint(rawBody);

        /*
         * A duplicate delivery is detected before anything is
         * written. The check covers an event that is not yet linked
         * to a key record.
         */
        Optional<AppSumoLicenseEvent> existing =
                eventRepository.findByPayloadFingerprint(fingerprint);

        if (existing.isPresent()) {
            return new WebhookOutcome(
                    payload.event(),
                    Outcome.DUPLICATE
            );
        }

        AppSumoLicenseEvent event = new AppSumoLicenseEvent();

        event.setEventType(eventType);
        event.setEventPriority(eventType.getPriority());
        event.setPayloadFingerprint(fingerprint);
        event.setEventCreatedAt(payload.createdAt());
        event.setEventTimestamp(payload.eventTimestamp());
        event.setReceivedLicenseStatus(payload.licenseStatus());
        event.setReceivedTierCode(resolveTierCode(payload.tier()));
        event.setTestEvent(Boolean.TRUE.equals(payload.test()));
        event.setProcessingStatus(LicenseEventProcessingStatus.PENDING);

        AppSumoLicenseKey keyRecord = resolveKeyRecord(payload);

        event.setLicenseKeyRecord(keyRecord);

        eventRepository.save(event);

        /*
         * A test event is recorded for the audit trail but must never
         * change a real licence.
         */
        if (event.isTestEvent()) {
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.IGNORED
            );

            event.setDetail(
                    "Test event recorded without changing licence state."
            );

            event.setProcessedAt(LocalDateTime.now(clock));

            return new WebhookOutcome(
                    payload.event(),
                    Outcome.IGNORED
            );
        }

        /*
         * A migrate event belongs to a deal add-on. Add-on
         * entitlements are out of scope, so the event is recorded and
         * acknowledged without changing any licence.
         */
        if (eventType == LicenseEventType.MIGRATE) {
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.IGNORED
            );

            event.setDetail(
                    "Migrate event recorded. Add-on entitlements are "
                            + "not applied."
            );

            event.setProcessedAt(LocalDateTime.now(clock));

            return new WebhookOutcome(
                    payload.event(),
                    Outcome.IGNORED
            );
        }

        Outcome outcome = applyEvent(event, payload, eventType, keyRecord);

        event.setProcessedAt(LocalDateTime.now(clock));

        return new WebhookOutcome(payload.event(), outcome);
    }

    /**
     * Reconciles an unmatched license key with a key record that has
     * since been linked to a licence.
     *
     * <p>The ordering watermark of the unmatched key is transferred to
     * the linked key record, so that an event recorded while the key
     * was unmatched, for example a deactivation, is not lost.
     *
     * <p>The reconciliation itself is performed by
     * {@link AppSumoLicenseReconciliationService}, which acquires the
     * unmatched record lock before the linked key lock. Keeping both
     * locks in one service is what stops the webhook transaction and
     * the OAuth confirmation transaction from waiting for each other.
     */
    @Override
    public boolean reconcileUnmatchedKey(String licenseKey) {

        if (licenseKey == null || licenseKey.isBlank()) {
            return false;
        }

        return reconciliationService.reconcileIfLinked(
                cipher.lookupHash(licenseKey)
        );
    }

    /**
     * Applies one event to the licence state and returns the outcome.
     */
    private Outcome applyEvent(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload,
            LicenseEventType eventType,
            AppSumoLicenseKey keyRecord) {

        if (eventType == LicenseEventType.PURCHASE) {
            return applyPurchase(event, payload);
        }

        if (eventType == LicenseEventType.UPGRADE
                || eventType == LicenseEventType.DOWNGRADE) {
            return applyKeyReplacement(event, payload, eventType);
        }

        if (eventType == LicenseEventType.ACTIVATE) {
            return applyActivate(event, payload);
        }

        if (eventType == LicenseEventType.DEACTIVATE) {
            return applyDeactivate(event, payload);
        }

        event.setProcessingStatus(
                LicenseEventProcessingStatus.IGNORED
        );

        return Outcome.IGNORED;
    }

    /**
     * A purchase creates an inactive placeholder.
     *
     * <p>The licence and key record are created only when the key is
     * not already known. A purchase for a key that is already linked
     * changes nothing.
     */
    private Outcome applyPurchase(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload) {

        if (event.getLicenseKeyRecord() != null) {
            /*
             * The key is already known. The purchase is recorded and
             * acknowledged, but nothing changes.
             */
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.IGNORED
            );

            event.setDetail(
                    "Purchase event for an already known license key."
            );

            return Outcome.IGNORED;
        }

        /*
         * A purchase event carries no account information, so there
         * is no Mess to attach the licence to. The key is recorded as
         * an unmatched key, so that the purchase survives until the
         * OAuth account linking, which is a later milestone.
         */
        return applyUnmatchedEvent(
                event,
                payload,
                LicenseEventType.PURCHASE
        );
    }

    /**
     * An activate event grants access for the key it names.
     */
    private Outcome applyActivate(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload) {

        AppSumoLicenseKey keyRecord = event.getLicenseKeyRecord();

        if (keyRecord == null) {
            /*
             * The key is not linked to a licence yet. The event is
             * recorded against the unmatched key, together with its
             * ordering watermark, so that a deactivation recorded
             * earlier for the same key is not undone by this later
             * delivery of an older activation.
             */
            return applyUnmatchedEvent(
                    event,
                    payload,
                    LicenseEventType.ACTIVATE
            );
        }

        keyRecord = lockKey(keyRecord);

        if (isSuperseded(keyRecord, event)) {
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.SUPERSEDED
            );

            event.setDetail(
                    "A later event was already applied for this key."
            );

            return Outcome.SUPERSEDED;
        }

        keyRecord.setKeyStatus(LicenseKeyStatus.ACTIVE);

        if (keyRecord.getActivatedAt() == null) {
            keyRecord.setActivatedAt(LocalDateTime.now(clock));
        }

        advanceWatermark(keyRecord, event);

        MessLicense license = keyRecord.getMessLicense();

        license.setLicenseStatus(LicenseStatus.ACTIVE);

        if (license.getActivatedAt() == null) {
            license.setActivatedAt(LocalDateTime.now(clock));
        }

        license.setDeactivatedAt(null);

        /*
         * A reactivation restores the owner of the mess. The data of
         * the mess was never touched by the suspension, so the mess
         * continues with the customers, the bills and the meal records
         * it had.
         */
        revocationService.restoreForReactivatedLicense(
                license.getMess().getMessId()
        );

        event.setProcessingStatus(LicenseEventProcessingStatus.APPLIED);

        event.setDetail("License activated.");

        return Outcome.APPLIED;
    }

    /**
     * An upgrade or a downgrade issues a new license key.
     *
     * <p>The new key is linked to the key it replaced through
     * prevLicenseKey. The previous key is deactivated, and the
     * replacement becomes the active key of the licence.
     *
     * <p>The separate deactivate event that AppSumo sends for the
     * previous key afterwards must not revoke the replacement. The
     * deactivate handler therefore only revokes the key the event
     * names, and never the licence of a key that has already been
     * superseded.
     */
    private Outcome applyKeyReplacement(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload,
            LicenseEventType eventType) {

        AppSumoLicenseKey previous = resolvePreviousKey(payload);

        if (previous == null) {
            /*
             * The previous key is not known. The event is recorded
             * and acknowledged, but no state can be changed.
             */
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.IGNORED
            );

            event.setDetail(
                    "The previous license key of the "
                            + eventType.name().toLowerCase()
                            + " event is not known."
            );

            return Outcome.IGNORED;
        }

        /*
         * The previous key is locked so that a concurrent delivery
         * for the same key cannot interleave with the replacement.
         */
        previous = lockKey(previous);

        AppSumoLicenseKey replacement =
                createReplacementKey(
                        previous,
                        payload,
                        eventType
                );

        previous.setKeyStatus(LicenseKeyStatus.DEACTIVATED);

        previous.setDeactivatedAt(LocalDateTime.now(clock));

        advanceWatermark(previous, event);

        replacement.setKeyStatus(LicenseKeyStatus.ACTIVE);

        replacement.setActivatedAt(LocalDateTime.now(clock));

        advanceWatermark(replacement, event);

        MessLicense license = previous.getMessLicense();

        license.setLicenseStatus(LicenseStatus.ACTIVE);

        license.setTierCode(resolveTierCode(payload.tier()));

        license.setDeactivatedAt(null);

        event.setLicenseKeyRecord(replacement);

        event.setProcessingStatus(LicenseEventProcessingStatus.APPLIED);

        event.setDetail(
                "License key replaced by a "
                        + eventType.name().toLowerCase() + " event."
        );

        return Outcome.APPLIED;
    }

    /**
     * A deactivate event revokes the key it names.
     *
     * <p>The received license_status is ignored. A refund sends
     * ACTIVE for a previously activated licence, so acting on the
     * status would leave a refunded licence active.
     */
    private Outcome applyDeactivate(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload) {

        AppSumoLicenseKey keyRecord = event.getLicenseKeyRecord();

        if (keyRecord == null) {
            /*
             * The key is not linked to a licence yet.
             *
             * The event is still acknowledged, because rejecting a
             * validly signed delivery makes AppSumo retry the same
             * body repeatedly. It is recorded against the unmatched
             * key, together with its ordering watermark, so that an
             * older activation delivered later cannot reactivate
             * the key.
             */
            return applyUnmatchedEvent(
                    event,
                    payload,
                    LicenseEventType.DEACTIVATE
            );
        }

        keyRecord = lockKey(keyRecord);

        if (isSuperseded(keyRecord, event)) {
            /*
             * A later event was already applied for this key, so
             * this event is stale.
             */
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.SUPERSEDED
            );

            event.setDetail(
                    "A later event was already applied for this key."
            );

            return Outcome.SUPERSEDED;
        }

        keyRecord.setKeyStatus(LicenseKeyStatus.DEACTIVATED);

        keyRecord.setDeactivatedAt(LocalDateTime.now(clock));

        advanceWatermark(keyRecord, event);

        /*
         * The licence is revoked only when the key that was
         * deactivated is still the current key of the licence. A
         * deactivate for a key that an upgrade already replaced
         * must not revoke the replacement.
         *
         * A key is superseded when another key record names it as the
         * key it replaced.
         */
        boolean isCurrentKey = !keyRepository
                .existsByPrevLicenseKey_AppSumoLicenseKeyId(
                        keyRecord.getAppSumoLicenseKeyId()
                );

        if (isCurrentKey) {
            MessLicense license = keyRecord.getMessLicense();

            license.setLicenseStatus(LicenseStatus.DEACTIVATED);

            license.setDeactivatedAt(LocalDateTime.now(clock));

            /*
             * The owner of the mess is suspended. Every
             * authentication path resolves the account from the
             * database, so the suspension stops the owner from
             * logging in, stops an existing token on the next request
             * and refuses a WebSocket connection.
             *
             * <p>No customer data is touched.
             */
            revocationService.suspendForDeactivatedLicense(
                    license.getMess().getMessId()
            );
        }

        event.setProcessingStatus(LicenseEventProcessingStatus.APPLIED);

        event.setDetail(
                isCurrentKey
                        ? "License deactivated."
                        : "Superseded license key deactivated. The "
                                + "replacement key was not revoked."
        );

        return Outcome.APPLIED;
    }

    /**
     * Creates the replacement key for an upgrade or a downgrade.
     */
    private AppSumoLicenseKey createReplacementKey(
            AppSumoLicenseKey previous,
            AppSumoWebhookRequest payload,
            LicenseEventType eventType) {

        String newKey = payload.licenseKey();

        if (newKey == null || newKey.isBlank()) {
            throw new BusinessException(
                    "The AppSumo webhook license key is missing."
            );
        }

        String lookupHash = cipher.lookupHash(newKey);

        Optional<AppSumoLicenseKey> existing =
                keyRepository.findByKeyLookupHash(lookupHash);

        if (existing.isPresent()) {
            /*
             * The replacement key is already known. This is a
             * repeated delivery of an event that was already
             * applied, and the existing record is reused.
             */
            return existing.get();
        }

        AppSumoLicenseKey replacement = new AppSumoLicenseKey();

        replacement.setMessLicense(previous.getMessLicense());
        replacement.setKeyCiphertext(cipher.encrypt(newKey));
        replacement.setKeyLookupHash(lookupHash);
        replacement.setPrevLicenseKey(previous);
        replacement.setKeyStatus(LicenseKeyStatus.INACTIVE);
        replacement.setTierCode(resolveTierCode(payload.tier()));

        return keyRepository.save(replacement);
    }

    /**
     * Resolves the key record an event applies to.
     *
     * <p>The key of an upgrade or a downgrade event is the
     * replacement key, which does not exist yet. Those events resolve
     * their previous key instead.
     */
    private AppSumoLicenseKey resolveKeyRecord(
            AppSumoWebhookRequest payload) {

        if (payload.licenseKey() == null
                || payload.licenseKey().isBlank()) {

            return null;
        }

        return keyRepository.findByKeyLookupHash(
                cipher.lookupHash(payload.licenseKey())
        ).orElse(null);
    }

    /**
     * Resolves the key an upgrade or a downgrade replaces.
     */
    private AppSumoLicenseKey resolvePreviousKey(
            AppSumoWebhookRequest payload) {

        if (payload.prevLicenseKey() == null
                || payload.prevLicenseKey().isBlank()) {

            return null;
        }

        return keyRepository.findByKeyLookupHash(
                cipher.lookupHash(payload.prevLicenseKey())
        ).orElse(null);
    }

    /**
     * Locks a key record for update.
     */
    private AppSumoLicenseKey lockKey(AppSumoLicenseKey keyRecord) {

        return keyRepository.findByIdForUpdate(
                keyRecord.getAppSumoLicenseKeyId()
        ).orElse(keyRecord);
    }

    /**
     * Requires the event to name a key that is linked to a licence.
     */
    /**
     * Records an event for a license key that is not linked to a
     * licence.
     *
     * <p>The key is recorded by its keyed lookup hash, together with
     * the event ordering watermark. The watermark is what stops an
     * older activation from reactivating a key that was deactivated
     * on AppSumo, even though the activation event was delivered
     * later.
     *
     * <p>The event is acknowledged rather than rejected, because
     * rejecting a validly signed delivery makes AppSumo retry the
     * same body repeatedly.
     */
    private Outcome applyUnmatchedEvent(
            AppSumoLicenseEvent event,
            AppSumoWebhookRequest payload,
            LicenseEventType eventType) {

        String lookupHash = cipher.lookupHash(payload.licenseKey());

        AppSumoUnmatchedLicenseKey unmatched =
                resolveUnmatchedKey(lookupHash);

        boolean isNew = unmatched.getAppSumoUnmatchedLicenseKeyId() == null;

        if (isNew) {
            unmatched.setKeyLookupHash(lookupHash);
            unmatched.setFirstSeenEventType(eventType.name());
            unmatched.setFirstSeenLicenseStatus(payload.licenseStatus());
            unmatched.setFirstSeenTierCode(resolveTierCode(payload.tier()));

            unmatched = unmatchedKeyRepository.save(unmatched);
        }

        event.setUnmatchedLicenseKeyRecord(unmatched);

        /*
         * The watermark of the unmatched key is compared against
         * this event, so that an event older than one already
         * recorded for this key does not change anything.
         */
        if (isSuperseded(unmatched, event)) {
            event.setProcessingStatus(
                    LicenseEventProcessingStatus.SUPERSEDED
            );

            event.setDetail(
                    "A later event was already recorded for this "
                            + "unmatched license key."
            );

            return Outcome.SUPERSEDED;
        }

        advanceWatermark(unmatched, event);

        /*
         * The key may have been linked to a licence while this event
         * was being processed, for example by an OAuth confirmation
         * that ran concurrently. The unmatched watermark must then be
         * transferred to the linked key, otherwise a deactivation
         * recorded in that window would be lost and a refunded
         * licence would stay active.
         *
         * The reconciliation runs after this transaction has
         * committed, in its own transaction, so that it never holds
         * the unmatched record lock while it waits for the key record
         * lock. Acquiring the two locks in the opposite order in two
         * different transactions would deadlock them against each
         * other.
         */
        scheduleReconciliationAfterCommit(lookupHash);

        event.setProcessingStatus(LicenseEventProcessingStatus.APPLIED);

        event.setDetail(
                "Event recorded for an unmatched license key. The key "
                        + "is not linked to a license yet."
        );

        return Outcome.APPLIED;
    }

    /**
     * Schedules a reconciliation attempt for after the current
     * transaction has committed.
     *
     * <p>The attempt is a no-op when the key is still not linked. It
     * is also repeated by the scheduled sweep, so a reconciliation
     * that is missed because the process stopped between the commit
     * and this callback is still retried later.
     *
     * <p>The lookup hash is passed on rather than the complete key,
     * so that the complete key never has to be held while the
     * reconciliation runs.
     */
    private void scheduleReconciliationAfterCommit(
            String keyLookupHash) {

        if (!TransactionSynchronizationManager
                .isSynchronizationActive()) {

            /*
             * There is no transaction to wait for. The call is made
             * directly, which starts its own transaction.
             */
            try {
                reconciliationService.reconcileIfLinked(
                        keyLookupHash
                );

            } catch (RuntimeException exception) {
                log.warn(
                        "The reconciliation of an unmatched AppSumo "
                                + "license key failed.",
                        exception
                );
            }

            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        try {
                            reconciliationService.reconcileIfLinked(
                                    keyLookupHash
                            );

                        } catch (RuntimeException exception) {
                            /*
                             * The delivery is already acknowledged and
                             * must not fail because of a reconciliation
                             * that did not run. The scheduled sweep
                             * retries it.
                             */
                            log.warn(
                                    "The reconciliation of an unmatched "
                                            + "AppSumo license key failed "
                                            + "after the webhook delivery. "
                                            + "The scheduled sweep will "
                                            + "retry it.",
                                    exception
                            );
                        }
                    }
                }
        );
    }

    /**
     * Resolves the unmatched key record for a lookup hash, creating a
     * new one when the key has not been seen before.
     */
    private AppSumoUnmatchedLicenseKey resolveUnmatchedKey(
            String lookupHash) {

        Optional<AppSumoUnmatchedLicenseKey> existing =
                unmatchedKeyRepository.findByKeyLookupHash(lookupHash);

        if (existing.isPresent()) {
            return lockUnmatchedKey(existing.get());
        }

        return new AppSumoUnmatchedLicenseKey();
    }

    /**
     * Locks an unmatched key record for update.
     */
    private AppSumoUnmatchedLicenseKey lockUnmatchedKey(
            AppSumoUnmatchedLicenseKey unmatched) {

        Long id = unmatched.getAppSumoUnmatchedLicenseKeyId();

        if (id == null) {
            return unmatched;
        }

        return unmatchedKeyRepository.findByIdForUpdate(id)
                .orElse(unmatched);
    }

    /**
     * Checks whether the event is older than the last event recorded
     * for an unmatched key.
     */
    private boolean isSuperseded(
            AppSumoUnmatchedLicenseKey unmatched,
            AppSumoLicenseEvent event) {

        Long lastCreatedAt = unmatched.getLastEventCreatedAt();

        if (lastCreatedAt == null) {
            return false;
        }

        if (event.getEventCreatedAt() < lastCreatedAt) {
            return true;
        }

        if (event.getEventCreatedAt() > lastCreatedAt) {
            return false;
        }

        Integer lastRank = unmatched.getLastEventRank();

        if (lastRank == null) {
            return false;
        }

        return event.getEventPriority() < lastRank;
    }

    /**
     * Advances the ordering watermark of an unmatched key record.
     */
    private void advanceWatermark(
            AppSumoUnmatchedLicenseKey unmatched,
            AppSumoLicenseEvent event) {

        unmatched.setLastEventCreatedAt(event.getEventCreatedAt());
        unmatched.setLastEventRank(event.getEventPriority());
        unmatched.setLastEventType(event.getEventType().name());
    }

    /**
     * Checks whether the event is older than the last applied event
     * for its key.
     *
     * <p>The ordering key is created_at. The event priority breaks a
     * tie, so a deactivate outranks an activate that shares the same
     * created_at and a refund always wins.
     */
    private boolean isSuperseded(
            AppSumoLicenseKey keyRecord,
            AppSumoLicenseEvent event) {

        Long lastCreatedAt = keyRecord.getLastEventCreatedAt();

        if (lastCreatedAt == null) {
            /*
             * No event has been applied for this key yet, so every
             * event must be evaluated.
             */
            return false;
        }

        if (event.getEventCreatedAt() < lastCreatedAt) {
            return true;
        }

        if (event.getEventCreatedAt() > lastCreatedAt) {
            return false;
        }

        Integer lastRank = keyRecord.getLastEventRank();

        if (lastRank == null) {
            return false;
        }

        /*
         * On a full tie the event is applied. A repeated delivery is
         * harmless, and a same priority event that is not a repeat
         * still applies.
         */
        return event.getEventPriority() < lastRank;
    }

    /**
     * Advances the ordering watermark of a key record.
     */
    private void advanceWatermark(
            AppSumoLicenseKey keyRecord,
            AppSumoLicenseEvent event) {

        keyRecord.setLastEventCreatedAt(event.getEventCreatedAt());
        keyRecord.setLastEventRank(event.getEventPriority());
        keyRecord.setLastEventType(event.getEventType().name());
    }

    /**
     * Parses the payload from the exact bytes AppSumo signed.
     */
    private AppSumoWebhookRequest parsePayload(byte[] rawBody) {

        JsonNode root;

        try {
            root = objectMapper.readTree(rawBody);

        } catch (Exception exception) {
            throw new BusinessException(
                    "The AppSumo webhook payload is not valid JSON."
            );
        }

        if (root == null || !root.isObject()) {
            throw new BusinessException(
                    "The AppSumo webhook payload is not a JSON object."
            );
        }

        return new AppSumoWebhookRequest(
                text(root, "license_key"),
                text(root, "prev_license_key"),
                text(root, "event"),
                number(root, "event_timestamp"),
                number(root, "created_at"),
                text(root, "license_status"),
                integer(root, "tier"),
                bool(root, "test"),
                text(root, "parent_license_key"),
                text(root, "partner_plan_name"),
                integer(root, "unit_quantity")
        );
    }

    /**
     * Resolves the event type and rejects an unsupported one.
     */
    private LicenseEventType resolveEventType(
            AppSumoWebhookRequest payload) {

        String event = payload.event();

        if (event == null || event.isBlank()) {
            throw new BusinessException(
                    "The AppSumo webhook event type is missing."
            );
        }

        try {
            return LicenseEventType.valueOf(
                    event.trim().toUpperCase()
            );

        } catch (IllegalArgumentException exception) {
            throw new BusinessException(
                    "The AppSumo webhook event type is not supported."
            );
        }
    }

    /**
     * Validates the fields an event type requires.
     */
    private void requireEventFields(
            AppSumoWebhookRequest payload,
            LicenseEventType eventType) {

        if (payload.licenseKey() == null
                || payload.licenseKey().isBlank()) {

            throw new BusinessException(
                    "The AppSumo webhook license key is missing."
            );
        }

        if (payload.createdAt() == null) {
            throw new BusinessException(
                    "The AppSumo webhook created_at is missing."
            );
        }

        if ((eventType == LicenseEventType.UPGRADE
                || eventType == LicenseEventType.DOWNGRADE)
                && (payload.prevLicenseKey() == null
                        || payload.prevLicenseKey().isBlank())) {

            throw new BusinessException(
                    "The AppSumo webhook previous license key is missing."
            );
        }
    }

    /**
     * Calculates the SHA-256 fingerprint of the exact raw body.
     *
     * <p>The fingerprint identifies one exact delivery. AppSumo
     * retransmits a webhook byte for byte, so a retry produces an
     * identical fingerprint.
     */
    private String fingerprint(byte[] rawBody) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(rawBody);

            StringBuilder builder = new StringBuilder(
                    hash.length * 2
            );

            for (byte value : hash) {
                builder.append(
                        Character.forDigit((value >> 4) & 0xF, 16)
                );

                builder.append(
                        Character.forDigit(value & 0xF, 16)
                );
            }

            return builder.toString();

        } catch (NoSuchAlgorithmException exception) {
            throw new BusinessException(
                    "The AppSumo webhook fingerprint could not be "
                            + "computed."
            );
        }
    }

    private String resolveTierCode(Integer tier) {

        if (tier == null) {
            return null;
        }

        return "TIER_" + tier;
    }

    private String text(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        if (!value.isValueNode()) {
            return null;
        }

        return value.asText();
    }

    private Long number(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null
                || value.isNull()
                || !value.isNumber()) {

            return null;
        }

        return value.asLong();
    }

    private Integer integer(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null
                || value.isNull()
                || !value.isNumber()) {

            return null;
        }

        return value.asInt();
    }

    private Boolean bool(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null
                || value.isNull()
                || !value.isBoolean()) {

            return null;
        }

        return value.asBoolean();
    }
}
