package com.smartmess.backend.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseProvider;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.MessLicenseRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseLinkService;
import com.smartmess.backend.service.AppSumoLicenseReconciliationService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.LicenseRevocationService;

/**
 * Links a staged AppSumo licence to a mess.
 *
 * <h2>Status handling</h2>
 *
 * <p>The event watermark of the key is the authority on its status.
 * The webhook path is the only writer of the watermark, and it
 * applies events in the documented order, so a key that has webhook
 * history already carries the correct status.
 *
 * <p>The status AppSumo reported is therefore only used to seed a key
 * that has no webhook history at all. A stale answer from AppSumo
 * can therefore never overwrite a newer event, and this path never
 * writes the watermark itself.
 *
 * <h2>Lock order</h2>
 *
 * <p>This transaction locks the licence and the key record. It never
 * locks an unmatched record. The reconciliation service owns the
 * unmatched record lock together with the key lock, so the two
 * transactions can never wait for each other.
 */
@Service
public class AppSumoLicenseLinkServiceImpl
        implements AppSumoLicenseLinkService {

    private static final int MASK_VISIBLE_CHARACTERS = 8;

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoLicenseLinkServiceImpl.class
            );

    private final MessLicenseRepository licenseRepository;

    private final AppSumoLicenseKeyRepository keyRepository;

    private final MessRepository messRepository;

    private final MessOwnerRepository messOwnerRepository;

    private final AppSumoLicenseKeyCipher cipher;

    private final AppSumoLicenseReconciliationService reconciliationService;

    private final LicenseRevocationService revocationService;

    private final Clock clock;

    public AppSumoLicenseLinkServiceImpl(
            MessLicenseRepository licenseRepository,
            AppSumoLicenseKeyRepository keyRepository,
            MessRepository messRepository,
            MessOwnerRepository messOwnerRepository,
            AppSumoLicenseKeyCipher cipher,
            AppSumoLicenseReconciliationService reconciliationService,
            LicenseRevocationService revocationService,
            Clock clock) {

        this.licenseRepository = licenseRepository;
        this.keyRepository = keyRepository;
        this.messRepository = messRepository;
        this.messOwnerRepository = messOwnerRepository;
        this.cipher = cipher;
        this.reconciliationService = reconciliationService;
        this.revocationService = revocationService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public AppSumoLinkedLicense link(
            String licenseKey,
            Long messId,
            String apiStatus,
            String tierCode) {

        if (licenseKey == null || licenseKey.isBlank()) {
            throw new BusinessException(
                    "The AppSumo license key is missing."
            );
        }

        String lookupHash = cipher.lookupHash(licenseKey);

        /*
         * The owner row is locked FIRST, before the key row.
         *
         * <p>The owner row always exists, so the lock is always
         * acquired. It is the stable lock of the linking of a mess,
         * because the licence of a mess may not exist yet.
         *
         * <p>The owner row is taken before the key row here for the
         * same reason the OAuth confirmation takes it before the key
         * row. The revocation of a revoked licence suspends the
         * owner, so this transaction ends up locking the owner row.
         * Locking it first means that every transaction that reaches
         * the key row through this path holds the owner row in the
         * same order, and two of them can never wait for each other.
         */
        messOwnerRepository.findByMess_MessIdForUpdate(messId);

        /*
         * The key row is locked before the licence is read.
         *
         * <p>Two concurrent confirmations of the same licence would
         * otherwise both find no licence and both create one. The
         * key row is the resource they contend for, because the
         * lookup hash of a key is unique across the whole schema, so
         * the second one waits for the first and then finds the key
         * that the first created.
         *
         * <p>The key lock is always taken before the unmatched
         * record lock, which is the canonical order. The
         * reconciliation service owns the unmatched lock together
         * with the key lock, so the two can never wait for each
         * other.
         */
        Optional<AppSumoLicenseKey> existing =
                keyRepository.findByKeyLookupHashForUpdate(lookupHash);

        if (existing.isPresent()) {

            AppSumoLicenseKey keyRecord = existing.get();

            /*
             * The licence is locked as well, after the key. The
             * licence is the commercial artefact, and a webhook that
             * revokes it writes the licence row. Without this lock
             * the link could write a licence that is based on a key
             * it read before that webhook committed.
             *
             * <p>The order is key, then licence, which is the order
             * every other path uses.
             */
            MessLicense linkedLicense = licenseRepository
                    .findByIdForUpdate(
                            keyRecord.getMessLicense()
                                    .getLicenseId()
                    )
                    .orElseThrow(() -> new BusinessException(
                            "The licence could not be found."
                    ));

            if (!linkedLicense.getMess().getMessId().equals(messId)) {
                /*
                 * The licence already belongs to another mess. The
                 * other mess is not named, so nothing about it can be
                 * learned from the refusal.
                 */
                throw new BusinessException(
                        "This AppSumo licence is already linked to "
                                + "another mess."
                );
            }

            /*
             * The key is already linked to this mess. The existing
             * records are reused, so that a repeated confirmation does
             * not create a second key row.
             */
            return linkExisting(
                    keyRecord,
                    linkedLicense,
                    apiStatus,
                    tierCode
            );
        }

        /*
         * The mess row is locked before the licence is read.
         *
         * <p>The mess row always exists, so the lock is always
         * acquired. It is the stable lock for the licence of a mess,
         * because a locking read of the licence row would lock
         * nothing while the licence does not exist yet, and two
         * concurrent links to the same mess would both create one.
         *
         * <p>The key lock is taken before the mess lock, and the
         * unmatched lock is always the last one, so the order is key,
         * mess, unmatched. The reconciliation service takes the
         * unmatched lock before the key lock, so the two transactions
         * do not hold the same pair in opposite orders.
         */
        Mess mess = messRepository.findByIdForUpdate(messId)
                .orElseThrow(() -> new BusinessException(
                        "The mess could not be found."
                ));

        Optional<MessLicense> existingLicense =
                licenseRepository.findByMess_MessIdForUpdate(messId);

        if (existingLicense.isPresent()) {
            /*
             * The mess already has a licence. Exactly one licence per
             * mess is enforced by the schema, so a different licence
             * cannot be linked to it.
             */
            throw new BusinessException(
                    "This mess already has an AppSumo licence. "
                            + "Disconnect it before linking another one."
            );
        }

        MessLicense license = new MessLicense();

        license.setMess(mess);
        license.setProvider(LicenseProvider.APPSUMO);
        license.setLicenseStatus(
                resolveLicenseStatus(apiStatus)
        );
        license.setTierCode(tierCode);

        applyTimestamps(license, apiStatus);

        license = licenseRepository.save(license);

        AppSumoLicenseKey keyRecord = new AppSumoLicenseKey();

        keyRecord.setMessLicense(license);
        keyRecord.setKeyCiphertext(cipher.encrypt(licenseKey));
        keyRecord.setKeyLookupHash(lookupHash);
        keyRecord.setKeyStatus(resolveKeyStatus(apiStatus));
        keyRecord.setTierCode(tierCode);

        keyRecord = keyRepository.save(keyRecord);

        boolean reconciled = reconcile(licenseKey);

        syncLicenseFromKey(license, keyRecord);

        licenseRepository.save(license);

        return toResponse(license, keyRecord, reconciled);
    }

    /**
     * Links a licence that is already linked to this mess.
     *
     * <p>The key keeps the status its webhook history gave it. Only a
     * key without any history is seeded from the status AppSumo
     * reported.
     */
    private AppSumoLinkedLicense linkExisting(
            AppSumoLicenseKey keyRecord,
            MessLicense license,
            String apiStatus,
            String tierCode) {

        if (tierCode != null) {
            keyRecord.setTierCode(tierCode);
            license.setTierCode(tierCode);
        }

        if (keyRecord.getLastEventCreatedAt() == null) {
            /*
             * The key has no webhook history, so the status AppSumo
             * reported is the best evidence available. The watermark
             * stays null, because this path does not invent an event.
             */
            keyRecord.setKeyStatus(resolveKeyStatus(apiStatus));

            applyTimestamps(keyRecord, apiStatus);
        }

        keyRepository.save(keyRecord);

        boolean reconciled = reconcile(
                cipher.decrypt(keyRecord.getKeyCiphertext())
        );

        syncLicenseFromKey(license, keyRecord);

        licenseRepository.save(license);

        return toResponse(license, keyRecord, reconciled);
    }

    /**
     * Reconciles the unmatched record of the license key.
     *
     * <p>The reconciliation must not run inside this transaction. It
     * needs the unmatched record lock as well as the key lock, and
     * this transaction already holds the key lock. Acquiring the two
     * in opposite orders in two transactions is a deadlock.
     *
     * <p>The reconciliation is therefore attempted after this
     * transaction has committed, in its own transaction, where it
     * acquires the unmatched record lock before the key lock.
     */
    private boolean reconcile(String licenseKey) {

        String lookupHash = cipher.lookupHash(licenseKey);

        if (!TransactionSynchronizationManager
                .isSynchronizationActive()) {

            try {
                return reconciliationService.reconcileIfLinked(
                        lookupHash
                );

            } catch (RuntimeException exception) {
                return false;
            }
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        try {
                            reconciliationService.reconcileIfLinked(
                                    lookupHash
                            );

                        } catch (RuntimeException exception) {
                            /*
                             * The link itself succeeded. The sweep
                             * retries the reconciliation, and the
                             * event ledger keeps the original
                             * delivery.
                             */
                            log.warn(
                                    "The reconciliation of an AppSumo "
                                            + "license key failed after "
                                            + "the licence was linked. "
                                            + "The scheduled sweep will "
                                            + "retry it.",
                                    exception
                            );
                        }
                    }
                }
        );

        return false;
    }

    /**
     * Mirrors the status of the key onto the licence.
     *
     * <p>The key is the authority. The reconciliation sets the key to
     * deactivated when it transfers a deactivation, and the licence
     * has to follow, otherwise a refunded licence would stay active.
     */
    private void syncLicenseFromKey(
            MessLicense license,
            AppSumoLicenseKey keyRecord) {

        if (keyRecord.getKeyStatus() == LicenseKeyStatus.DEACTIVATED) {

            license.setLicenseStatus(LicenseStatus.DEACTIVATED);
            license.setDeactivatedAt(LocalDateTime.now(clock));

            /*
             * The owner is suspended, because the key was already
             * deactivated when the licence was linked. A licence that
             * was deactivated before it was linked must not leave a
             * usable account behind.
             */
            revocationService.suspendForDeactivatedLicense(license);

            return;
        }

        if (keyRecord.getKeyStatus() == LicenseKeyStatus.ACTIVE) {

            license.setLicenseStatus(LicenseStatus.ACTIVE);

            if (license.getActivatedAt() == null) {
                license.setActivatedAt(LocalDateTime.now(clock));
            }

            license.setDeactivatedAt(null);

            /*
             * The owner is restored, because a licence that is
             * active again may not leave a suspended owner behind.
             */
            revocationService.restoreForReactivatedLicense(license);

            return;
        }

        license.setLicenseStatus(LicenseStatus.INACTIVE);
    }

    private void applyTimestamps(
            AppSumoLicenseKey keyRecord,
            String apiStatus) {

        if (resolveKeyStatus(apiStatus) == LicenseKeyStatus.ACTIVE) {

            if (keyRecord.getActivatedAt() == null) {
                keyRecord.setActivatedAt(LocalDateTime.now(clock));
            }

        } else if (resolveKeyStatus(apiStatus)
                == LicenseKeyStatus.DEACTIVATED) {

            keyRecord.setDeactivatedAt(LocalDateTime.now(clock));
        }
    }

    private void applyTimestamps(
            MessLicense license,
            String apiStatus) {

        if (resolveLicenseStatus(apiStatus)
                == LicenseStatus.ACTIVE) {

            if (license.getActivatedAt() == null) {
                license.setActivatedAt(LocalDateTime.now(clock));
            }

        } else if (resolveLicenseStatus(apiStatus)
                == LicenseStatus.DEACTIVATED) {

            license.setDeactivatedAt(LocalDateTime.now(clock));
        }
    }

    /**
     * Maps the status AppSumo reported onto a licence status.
     *
     * <p>An unknown status is treated as inactive, which is the
     * conservative choice. A licence that is not known to be active
     * never grants access.
     */
    private LicenseStatus resolveLicenseStatus(String apiStatus) {

        if (apiStatus == null) {
            return LicenseStatus.INACTIVE;
        }

        return switch (apiStatus.trim().toLowerCase()) {
            case "active" -> LicenseStatus.ACTIVE;
            case "deactivated" -> LicenseStatus.DEACTIVATED;
            default -> LicenseStatus.INACTIVE;
        };
    }

    private LicenseKeyStatus resolveKeyStatus(String apiStatus) {

        if (apiStatus == null) {
            return LicenseKeyStatus.INACTIVE;
        }

        return switch (apiStatus.trim().toLowerCase()) {
            case "active" -> LicenseKeyStatus.ACTIVE;
            case "deactivated" -> LicenseKeyStatus.DEACTIVATED;
            default -> LicenseKeyStatus.INACTIVE;
        };
    }

    private AppSumoLinkedLicense toResponse(
            MessLicense license,
            AppSumoLicenseKey keyRecord,
            boolean reconciled) {

        return new AppSumoLinkedLicense(
                true,
                license.getLicenseStatus().name(),
                license.getTierCode(),
                reconciled,
                maskKey(keyRecord)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public AppSumoLinkedLicense currentLicenseOfMess(Long messId) {

        Optional<MessLicense> license =
                licenseRepository.findByMess_MessId(messId);

        if (license.isEmpty()) {
            return new AppSumoLinkedLicense(
                    false,
                    null,
                    null,
                    false,
                    null
            );
        }

        AppSumoLicenseKey key = keyRepository
                .findFirstByMessLicense_LicenseIdOrderByCreatedAtDesc(
                        license.get().getLicenseId()
                )
                .orElse(null);

        return new AppSumoLinkedLicense(
                true,
                license.get().getLicenseStatus().name(),
                license.get().getTierCode(),
                false,
                key == null ? null : maskKey(key)
        );
    }

    /**
     * Masks the license key so that it never reaches a client.
     */
    private String maskKey(AppSumoLicenseKey keyRecord) {

        if (keyRecord == null
                || keyRecord.getKeyCiphertext() == null
                || keyRecord.getKeyCiphertext().length == 0) {

            return null;
        }

        StringBuilder builder = new StringBuilder();

        for (int index = 0; index < MASK_VISIBLE_CHARACTERS; index++) {
            builder.append('*');
        }

        return builder.toString();
    }
}
