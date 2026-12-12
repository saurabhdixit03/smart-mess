package com.smartmess.backend.enums;

/**
 * The AppSumo webhook event types supported by this milestone.
 *
 * <p>Each type carries the documented ordering priority. Events are
 * ordered per license key by {@code created_at}, and the priority
 * breaks ties when two events share the same {@code created_at}.
 */
public enum LicenseEventType {

    /*
     * The customer purchased the licence.
     * Priority 0.
     */
    PURCHASE(0),

    /*
     * The customer activated the licence.
     * Priority 1.
     */
    ACTIVATE(1),

    /*
     * The customer upgraded to a higher tier.
     * A new license key is issued and the previous key is supplied.
     * Priority 1.
     */
    UPGRADE(1),

    /*
     * The customer downgraded to a lower tier.
     * A new license key is issued and the previous key is supplied.
     * Priority 1.
     */
    DOWNGRADE(1),

    /*
     * The licence was revoked, for example by a refund.
     * Priority 2.
     */
    DEACTIVATE(2),

    /*
     * An add-on was migrated to a new parent key.
     * Recorded for diagnostics only in this milestone. Add-on
     * entitlements are not applied.
     * Priority 1.
     */
    MIGRATE(1);

    private final int priority;

    LicenseEventType(int priority) {
        this.priority = priority;
    }

    /**
     * The ordering priority used to break ties on equal
     * {@code created_at} values.
     */
    public int getPriority() {
        return priority;
    }
}
