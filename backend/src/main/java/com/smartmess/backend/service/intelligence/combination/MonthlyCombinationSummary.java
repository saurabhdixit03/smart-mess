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
 * @param oneStarCount        derived ratings below 1.5
 * @param twoStarCount        derived ratings from 1.5 up to 2.5
 * @param threeStarCount      derived ratings from 2.5 up to 3.5
 * @param fourStarCount       derived ratings from 3.5 up to 4.5
 * @param fiveStarCount       derived ratings from 4.5 upwards
 */
public record MonthlyCombinationSummary(

        String combinationKey,

        MealSession mealSession,

        YearMonth month,

        long menuOccurrences,

        long feedbackSubmissions,

        long derivedRatingCount,

        Double derivedAverageRating,

        long oneStarCount,

        long twoStarCount,

        long threeStarCount,

        long fourStarCount,

        long fiveStarCount
) {
}
