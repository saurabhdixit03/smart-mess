package com.smartmess.backend.enums;

/**
 * The commercial status of a licence.
 *
 * <p>This is deliberately separate from
 * {@link MessOwnerStatus}. The two are different concerns: the licence
 * says what the mess bought and the owner status says whether the
 * account may be used.
 *
 * <p>A deactivated licence suspends the owner, because a refunded
 * licence must not keep working. A reactivated licence restores an
 * owner that the licence suspended. It never restores an owner that
 * was disabled by a person, because that was a decision of a person.
 *
 * <p>The values mirror the statuses reported by AppSumo.
 */
public enum LicenseStatus {

    /*
     * The licence exists but has not been activated yet.
     */
    INACTIVE,

    /*
     * The licence is active and grants access.
     */
    ACTIVE,

    /*
     * The licence was revoked, for example by a refund or a
     * deactivation event.
     */
    DEACTIVATED
}
