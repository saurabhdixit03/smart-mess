package com.smartmess.backend.enums;

/**
 * The processing outcome of a single AppSumo webhook delivery.
 *
 * <p>Every verified delivery is recorded, including deliveries that
 * were not applied, so the ledger remains a complete audit trail.
 */
public enum LicenseEventProcessingStatus {

    /*
     * The event was recorded and is awaiting processing.
     */
    PENDING,

    /*
     * The event was applied to the licence state.
     */
    APPLIED,

    /*
     * The same event was already applied. A duplicate delivery is
     * harmless and is not applied again.
     */
    DUPLICATE,

    /*
     * A later event had already been applied for this license key, so
     * this event was skipped. The delivery is still acknowledged.
     */
    SUPERSEDED,

    /*
     * The event was recorded but has no effect in this milestone,
     * for example an add-on migrate event.
     */
    IGNORED,

    /*
     * Processing failed. The delivery must be retried by AppSumo.
     */
    FAILED
}
