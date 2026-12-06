package com.smartmess.backend.dto.response.ai;

import com.smartmess.backend.enums.MealSession;

/**
 * The current-versus-previous comparison of one menu combination.
 *
 * <p>The comparison uses the analysis period of the mess, which is
 * the same period the AI analysis used. The previous window has the
 * same length and never overlaps the current window.
 *
 * <p>When either window has no derived ratings, the trend is
 * INSUFFICIENT_DATA. A trend is never invented from a window without
 * evidence.
 */
public record MenuCombinationComparisonResponse(

        String combinationSignature,

        MealSession mealSession,

        String sabjiOneDishName,

        String sabjiTwoDishName,

        WindowStatistics currentPeriod,

        WindowStatistics previousPeriod,

        String trend
) {

    /**
     * The statistics of one comparison window.
     */
    public record WindowStatistics(

            long menuOccurrences,

            long feedbackSubmissions,

            long derivedRatingCount,

            Double derivedAverageRating
    ) {
    }
}
