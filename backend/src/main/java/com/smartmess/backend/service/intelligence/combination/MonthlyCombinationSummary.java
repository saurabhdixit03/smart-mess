package com.smartmess.backend.service.intelligence.combination;

import java.time.YearMonth;

import com.smartmess.backend.enums.MealSession;

/**
 * One monthly bucket of the historical performance of a menu
 * combination.
 *
 * @param combinationKey      canonical identity of the combination
 * @param mealSession         the session this combination belongs to
 * @param month               the calendar month of the bucket
 * @param menuOccurrences     distinct Menu records served this combination
 * @param feedbackSubmissions distinct MealFeedback submissions
 * @param derivedRatingCount  number of valid derived combination ratings
 * @param derivedAverageRating mean of the derived combination ratings
 */
public record MonthlyCombinationSummary(

        String combinationKey,

        MealSession mealSession,

        YearMonth month,

        long menuOccurrences,

        long feedbackSubmissions,

        long derivedRatingCount,

        Double derivedAverageRating
) {
}
