package com.smartmess.backend.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.smartmess.backend.entity.AppSumoLicenseKey;
import com.smartmess.backend.entity.AppSumoUnmatchedLicenseKey;
import com.smartmess.backend.entity.MessLicense;
import com.smartmess.backend.enums.LicenseEventType;
import com.smartmess.backend.enums.LicenseKeyStatus;
import com.smartmess.backend.enums.LicenseStatus;
import com.smartmess.backend.repository.AppSumoLicenseKeyRepository;
import com.smartmess.backend.repository.AppSumoUnmatchedLicenseKeyRepository;
import com.smartmess.backend.service.AppSumoLicenseReconciliationService;
import com.smartmess.backend.service.LicenseRevocationService;

/**
 * Moves the ordering watermark of an unmatched license key onto the
 * key record the key has since been linked to.
 *
 * <h2>Why the reconciliation is a separate service</h2>
 *
 * <p>The reconciliation needs two locks: the unmatched record and
 * the linked key record. The webhook processing transaction already
 * holds the unmatched record lock, and the OAuth confirmation
 * transaction already holds the key record lock. If either of them
 * acquired the second lock as well, the two transactions would wait
 * for each other and deadlock.
 *
 * <p>This service therefore acquires both locks itself, in one
 * fixed order, and it is called from outside the transactions that
 * produce the state it reconciles. The webhook transaction and the
 * OAuth transaction each acquire at most one of the two locks.
 *
 * <h2>Why the reads are locking reads</h2>
 *
 * <p>The lookups are pessimistic write reads. A pessimistic read in
 * InnoDB is a current read, so it sees the latest committed data
 * rather than the snapshot the calling transaction started with.
 * That is what lets the reconciliation find a key that a concurrent
 * transaction committed after the caller took its snapshot, which is
 * exactly the race the reconciliation exists to close.
 */
@Service
public class AppSumoLicenseReconciliationServiceImpl
        implements AppSumoLicenseReconciliationService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoLicenseReconciliationServiceImpl.class
            );

    private final AppSumoUnmatchedLicenseKeyRepository unmatchedRepository;

    private final AppSumoLicenseKeyRepository keyRepository;

    private final LicenseRevocationService revocationService;

    private final Clock clock;

    public AppSumoLicenseReconciliationServiceImpl(
            AppSumoUnmatchedLicenseKeyRepository unmatchedRepository,
            AppSumoLicenseKeyRepository keyRepository,
            LicenseRevocationService revocationService,
            Clock clock) {

        this.unmatchedRepository = unmatchedRepository;
        this.keyRepository = keyRepository;
        this.revocationService = revocationService;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean reconcileIfLinked(String keyLookupHash) {

        if (keyLookupHash == null || keyLookupHash.isBlank()) {
            return false;
        }

        /*
         * The unmatched record is locked FIRST. The key record is
         * locked second. This order is the canonical one and is never
         * reversed.
         */
        Optional<AppSumoUnmatchedLicenseKey> unmatched =
                unmatchedRepository.findByKeyLookupHashForUpdate(
                        keyLookupHash
                );

        if (unmatched.isEmpty()) {
            /*
             * The key was never seen while it was unlinked. There is
             * nothing to reconcile, and nothing is marked as
             * reconciled, so a later call can still transfer a
             * watermark that has since been recorded.
             */
            return false;
        }

        AppSumoUnmatchedLicenseKey record = unmatched.get();

        if (record.getReconciledAt() != null) {
            /*
             * The key was reconciled already. Reconciling twice would
             * move the watermark backwards.
             */
            return false;
        }

        Optional<AppSumoLicenseKey> linked =
                keyRepository.findByKeyLookupHashForUpdate(keyLookupHash);

        if (linked.isEmpty()) {
            /*
             * The key is still not linked to a licence. The unmatched
             * record is deliberately left unreconciled, so that the
             * reconciliation is retried when the key is linked.
             */
            return false;
        }

        AppSumoLicenseKey keyRecord = linked.get();

        /*
         * The watermark of the unmatched key is only transferred when
         * it is newer than the watermark of the linked key. The
         * linked key may already have received newer events.
         */
        if (record.getLastEventCreatedAt() != null
                && (keyRecord.getLastEventCreatedAt() == null
                        || record.getLastEventCreatedAt()
                                > keyRecord.getLastEventCreatedAt())) {

            keyRecord.setLastEventCreatedAt(
                    record.getLastEventCreatedAt()
            );

            keyRecord.setLastEventRank(record.getLastEventRank());

            keyRecord.setLastEventType(record.getLastEventType());

            /*
             * The unmatched record carried a deactivation, so the
             * linked key must not be active.
             */
            if (record.getLastEventType() != null
                    && LicenseEventType.DEACTIVATE.name()
                            .equals(record.getLastEventType())) {

                keyRecord.setKeyStatus(LicenseKeyStatus.DEACTIVATED);

                keyRecord.setDeactivatedAt(LocalDateTime.now(clock));

                revokeLicence(keyRecord);
            }
        }

        record.setReconciledAt(LocalDateTime.now(clock));

        return true;
    }

    /**
     * Revokes the licence of a key that was deactivated.
     *
     * <p>The key record and the licence record have to agree. The
     * licence is the commercial artefact the application reads, so a
     * key that is deactivated while its licence stays active would
     * leave a refunded licence usable.
     *
     * <p>The licence is only revoked when the key is still the
     * current key of its licence. A deactivate for a key that an
     * upgrade already replaced must not revoke the replacement. This
     * is the same rule the webhook applies when it processes a
     * deactivation directly.
     */
    private void revokeLicence(AppSumoLicenseKey keyRecord) {

        boolean isCurrentKey = !keyRepository
                .existsByPrevLicenseKey_AppSumoLicenseKeyId(
                        keyRecord.getAppSumoLicenseKeyId()
                );

        if (!isCurrentKey) {
            return;
        }

        MessLicense license = keyRecord.getMessLicense();

        license.setLicenseStatus(LicenseStatus.DEACTIVATED);

        license.setDeactivatedAt(LocalDateTime.now(clock));

        /*
         * The owner is suspended after this transaction has
         * committed.
         *
         * <p>This transaction holds the unmatched record and the key
         * row. The OAuth confirmation takes the owner row before the
         * key row, so taking the owner row here would place it after
         * the key row and the two transactions would deadlock.
         *
         * <p>The suspension therefore runs in its own transaction,
         * after the commit, where it locks the owner row and nothing
         * else.
         */
        scheduleRevocation(license.getMess().getMessId());
    }

    /**
     * Suspends the owner of a revoked licence after the commit.
     *
     * <p>The revocation is deferred rather than skipped. A failure of
     * the suspension does not undo the deactivation of the licence,
     * and the suspension of the owner is retried by the next
     * reconciliation, because the licence is still deactivated and
     * the owner is not yet suspended.
     *
     * <p>The mess id is passed rather than the licence. The callback
     * runs after the transaction has closed, so an entity that is
     * carried into it is detached and its lazy associations can no
     * longer be read. A failure of that kind would be swallowed,
     * because the failure of an after commit callback is only logged.
     */
    private void scheduleRevocation(Long messId) {

        if (!TransactionSynchronizationManager
                .isSynchronizationActive()) {

            /*
             * There is no transaction to defer to, which happens when
             * the reconciliation runs outside a transaction. The
             * revocation is applied directly.
             */
            revocationService
                    .suspendForDeactivatedLicenseInOwnTransaction(
                            messId
                    );
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        try {
                            revocationService
                                    .suspendForDeactivatedLicenseInOwnTransaction(
                                            messId
                                    );

                        } catch (RuntimeException exception) {
                            log.warn(
                                    "The suspension of the owner of a "
                                            + "deactivated AppSumo licence "
                                            + "failed after the "
                                            + "reconciliation. The next "
                                            + "reconciliation will retry "
                                            + "it.",
                                    exception
                            );
                        }
                    }
                }
        );
    }
}
