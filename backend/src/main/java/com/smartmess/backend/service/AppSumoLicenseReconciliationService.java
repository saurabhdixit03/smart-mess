package com.smartmess.backend.service;

/**
 * Transfers the ordering watermark of an unmatched license key to the
 * key record the key has since been linked to.
 *
 * <p>An AppSumo event can name a key that is not linked to a licence
 * yet. Such an event is recorded against an unmatched key, together
 * with its ordering watermark, so that an older activation cannot
 * reactivate a key that was deactivated on AppSumo.
 *
 * <p>When the key is linked later, the watermark has to be moved to
 * the linked key record, otherwise a deactivation recorded while the
 * key was unmatched is lost and a refunded licence stays active.
 *
 * <h2>Lock order</h2>
 *
 * <p>This service acquires the unmatched record lock BEFORE the
 * linked key lock, always. No other transaction acquires the two in
 * the opposite order, so the two can never deadlock against each
 * other. The webhook processing transaction and the OAuth confirmation
 * transaction each acquire at most one of the two locks.
 *
 * <h2>Repeatability</h2>
 *
 * <p>The reconciliation is safe to call repeatedly. A call that finds
 * nothing to reconcile changes nothing and does not mark anything as
 * reconciled, so a later call can still transfer a watermark that has
 * since been recorded.
 */
public interface AppSumoLicenseReconciliationService {

    /**
     * Reconciles the unmatched record of a license key with the key
     * record it has since been linked to.
     *
     * <p>The method takes the lookup hash of the license key rather
     * than the key itself, so that the complete key never has to be
     * held while the reconciliation runs.
     *
     * @param keyLookupHash the keyed HMAC lookup hash of the license
     *                      key.
     * @return true when an unmatched record was found and its
     *         watermark was transferred to the linked key.
     */
    boolean reconcileIfLinked(String keyLookupHash);
}
