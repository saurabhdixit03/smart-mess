package com.smartmess.backend.service;

import com.smartmess.backend.entity.MessLicense;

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
     * @param license the licence that was deactivated.
     */
    void suspendForDeactivatedLicense(MessLicense license);

    /**
     * Restores the owner of a mess whose licence was reactivated.
     *
     * <p>The owner is only restored when the licence of the mess is
     * active again. A licence that is still deactivated does not
     * restore anything.
     *
     * <p>An owner that was disabled administratively is not restored.
     * A reactivation of the licence must never silently enable an
     * account that a person disabled on purpose.
     *
     * @param license the licence that was reactivated.
     */
    void restoreForReactivatedLicense(MessLicense license);
}
