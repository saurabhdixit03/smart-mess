package com.smartmess.backend.enums;

/**
 * The status of an individual AppSumo license key.
 *
 * <p>A licence can hold several key records over its lifetime, because
 * every upgrade or downgrade issues a new key. This status therefore
 * describes one key, not the licence as a whole.
 *
 * <p>The values mirror the statuses reported by AppSumo.
 */
public enum LicenseKeyStatus {

    /*
     * The key exists but has not been activated yet.
     */
    INACTIVE,

    /*
     * The key is active and grants access.
     */
    ACTIVE,

    /*
     * The key was revoked, for example by a refund, an explicit
     * deactivation event, or by being superseded by an upgrade or
     * downgrade.
     */
    DEACTIVATED
}
