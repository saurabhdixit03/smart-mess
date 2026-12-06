package com.smartmess.backend.enums;

/**
 * The outcome of one intelligence category within an analysis run.
 *
 * A category that was eligible and analysed successfully is
 * distinguishable from a category that never had sufficient evidence.
 */
public enum IntelligenceCategoryStatus {

    /**
     * The category had sufficient evidence and was analysed.
     */
    ELIGIBLE,

    /**
     * The category did not have sufficient evidence and was skipped.
     */
    INELIGIBLE,

    /**
     * The category was not evaluated.
     *
     * This is the state of analysis runs created before per-category
     * statuses were recorded.
     */
    NOT_EVALUATED
}
