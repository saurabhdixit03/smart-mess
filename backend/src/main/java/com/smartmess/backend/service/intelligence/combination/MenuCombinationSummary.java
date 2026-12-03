package com.smartmess.backend.service.intelligence.combination;

import java.util.List;
import java.util.Map;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.intelligence.ProcessedFeedbackComment;

/**
 * Aggregated analytical evidence for one canonical menu combination.
 *
 * The primary combination is the pair of Sabji dishes served
 * together. Lunch and Dinner are always analysed separately.
 *
 * <p>All rating values in this record are DERIVED COMBINATION METRICS.
 * They are calculated from the two primary Sabji dish ratings within
 * each feedback submission. They are NOT customer-submitted overall
 * meal ratings, and the application does not collect such a rating.
 *
 * @param combinationKey             canonical identity of the combination
 * @param mealSession                the session this combination belongs to
 * @param sabjiOneDishId             primary Sabji dish, slot order preserved
 * @param sabjiOneDishName           display name of the primary Sabji dish
 * @param sabjiTwoDishId             primary Sabji dish, slot order preserved
 * @param sabjiTwoDishName           display name of the primary Sabji dish
 * @param menuOccurrences            distinct Menu records served this combination
 * @param feedbackSubmissions        distinct MealFeedback submissions
 * @param distinctCustomers          distinct customers behind those submissions
 * @param derivedRatingCount         number of valid derived combination ratings
 * @param derivedAverageRating       mean of the derived combination ratings
 * @param oneStarCount               derived ratings below 1.5
 * @param twoStarCount               derived ratings from 1.5 up to 2.5
 * @param threeStarCount             derived ratings from 2.5 up to 3.5
 * @param fourStarCount              derived ratings from 3.5 up to 4.5
 * @param fiveStarCount              derived ratings from 4.5 upwards
 * @param consistencyScore           normalized rating spread, or null when undefined
 * @param performanceClassification  deterministic classification, or null when undefined
 * @param mealOptionBreakdown        supporting MealOption counts
 * @param mealOptionAverageDifference HALF minus FULL average, when both are evidenced
 * @param supportingDishVariations   secondary supporting dish dimensions
 * @param overallComments            overall meal comments for this combination
 * @param pairDishComments           dish-specific comments about the two Sabji dishes
 */
public record MenuCombinationSummary(

        String combinationKey,

        MealSession mealSession,

        Long sabjiOneDishId,

        String sabjiOneDishName,

        Long sabjiTwoDishId,

        String sabjiTwoDishName,

        long menuOccurrences,

        long feedbackSubmissions,

        long distinctCustomers,

        long derivedRatingCount,

        Double derivedAverageRating,

        long oneStarCount,

        long twoStarCount,

        long threeStarCount,

        long fourStarCount,

        long fiveStarCount,

        Double consistencyScore,

        PerformanceClassification performanceClassification,

        Map<MealOption, Long> mealOptionBreakdown,

        Double mealOptionAverageDifference,

        List<SupportingDishVariation> supportingDishVariations,

        List<ProcessedFeedbackComment> overallComments,

        List<ProcessedFeedbackComment> pairDishComments
) {
}
