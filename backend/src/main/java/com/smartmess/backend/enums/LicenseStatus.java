package com.smartmess.backend.enums;

/**
 * The commercial status of a licence.
 *
 * <p>This is deliberately separate from
 * {@link MessOwnerStatus}. A commercial licence being deactivated never
 * changes the owner account status, so a manually disabled owner stays
 * disabled and a licensed owner is never silently disabled.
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
