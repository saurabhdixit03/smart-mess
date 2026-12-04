package com.smartmess.backend.dto.response.ai;

import com.smartmess.backend.enums.MealSession;

/**
 * One monthly bucket of the historical performance of a menu
 * combination.
 *
 * <p>Only months that actually contain data are returned. A month
 * without data is omitted rather than reported with a zero value,
 * because a zero would suggest that the combination was served and
 * received no feedback, which is a different statement.
 *
 * <p>The derived average rating uses the same derived combination
 * rating as every other place: the mean of the two primary Sabji
 * ratings within a single feedback submission.
 */
public record MenuCombinationHistoryResponse(

        String combinationSignature,

        MealSession mealSession,

        String month,

        long menuOccurrences,

        long feedbackSubmissions,

        long derivedRatingCount,

        Double derivedAverageRating
) {
}
