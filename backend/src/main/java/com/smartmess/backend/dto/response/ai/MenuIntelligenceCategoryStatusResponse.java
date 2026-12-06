package com.smartmess.backend.dto.response.ai;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;

/**
 * The per-category status of the latest menu intelligence analysis.
 *
 * <p>Each intelligence category reports its own status, skip reason
 * and human-readable explanation. One category being ineligible never
 * affects another category.
 *
 * <p>A run created before the per-category statuses were recorded
 * keeps a null status in the database, which is reported as
 * NOT_EVALUATED.
 */
public record MenuIntelligenceCategoryStatusResponse(

        AnalysisRunStatus runStatus,

        LocalDate periodStart,

        LocalDate periodEnd,

        LocalDateTime completedAt,

        List<CategoryStatus> categories
) {

    /**
     * The status of one intelligence category.
     *
     * @param category    the intelligence category
     * @param status      the category status, never null
     * @param skipReason  the stable machine-readable skip reason code,
     *                    or null when the category was eligible
     * @param explanation the human-readable explanation of the status
     */
    public record CategoryStatus(

            IntelligenceCategory category,

            IntelligenceCategoryStatus status,

            String skipReason,

            String explanation
    ) {
    }
}
