package com.smartmess.backend.service.intelligence;

import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;

/**
 * The outcome of one intelligence category within an analysis run.
 *
 * @param category   the intelligence category
 * @param status     whether the category was eligible
 * @param skipReason why the category was skipped, or null when eligible
 */
public record IntelligenceCategoryOutcome(

        IntelligenceCategory category,

        IntelligenceCategoryStatus status,

        String skipReason
) {

    public static IntelligenceCategoryOutcome eligible(
            IntelligenceCategory category) {

        return new IntelligenceCategoryOutcome(
                category,
                IntelligenceCategoryStatus.ELIGIBLE,
                null
        );
    }

    public static IntelligenceCategoryOutcome ineligible(
            IntelligenceCategory category,
            String skipReason) {

        return new IntelligenceCategoryOutcome(
                category,
                IntelligenceCategoryStatus.INELIGIBLE,
                skipReason
        );
    }
}
