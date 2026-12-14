package com.smartmess.backend.service;

/**
 * Suspends and restores the owner of a mess when its licence is
 * revoked or reactivated.
 *
 * <p>A revoked licence has to stop the owner from using the
 * application. It is done by flipping the account status, because
 * every authentication path of the application resolves the account
 * from the database on every request. A suspended owner therefore
 * cannot log in again, an existing token stops working on the next
 * request, and a WebSocket connection is refused.
 *
 * <p>No customer data is touched. A suspension never deletes a
 * customer, a bill, a meal record or a payment. The data of a mess
 * whose licence was refunded stays exactly where it is, so that a
 * reactivation restores the mess with its history intact.
 *
 * <h2>Why the caller decides and this service only applies</h2>
 *
 * <p>The caller is the one that knows what happened to the licence,
 * because it is the one that changed it. This service therefore never
 * reads the licence. It only applies the decision to the owner.
 *
 * <p>That matters for two reasons. A licence that is read here would
 * be read in this service's own transaction, which cannot see a
 * licence status that the caller has not committed yet. And an entity
 * that is carried into an after commit callback is detached, so its
 * lazy associations can no longer be read. Both failures would be
 * swallowed, because the failure of an after commit callback is only
 * logged.
 */
public interface LicenseRevocationService {

    /**
     * Suspends the owner of a mess whose licence was revoked.
     *
     * <p>The suspension is idempotent. An owner that is already
     * suspended by the licence stays suspended.
     *
     * <p>An owner that was disabled administratively is not touched.
     * A person decided that, and only a person may undo it.
     *
     * @param messId the mess whose licence was deactivated.
     */
    void suspendForDeactivatedLicense(Long messId);

    /**
     * Suspends the owner of a mess in a transaction of its own.
     *
     * <p>This is the variant for an after commit callback, which runs
     * while the transaction that produced the licence is completing.
     * A method that joined that transaction would run its locking
     * read on a transaction that has already committed.
     *
     * @param messId the mess whose licence was deactivated.
     */
    void suspendForDeactivatedLicenseInOwnTransaction(Long messId);

    /**
     * Restores the owner of a mess whose licence was reactivated.
     *
     * <p>An owner that was disabled administratively is not restored.
     * A reactivation of the licence must never silently enable an
     * account that a person disabled on purpose.
     *
     * @param messId the mess whose licence was reactivated.
     */
    void restoreForReactivatedLicense(Long messId);
}
