package com.smartmess.backend.service.intelligence;

import java.util.List;
import java.util.Map;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.intelligence.combination.PerformanceClassification;
import com.smartmess.backend.service.intelligence.combination.SupportingDishVariation;

/**
 * The evidence of one eligible menu combination, prepared for the
 * AI model.
 *
 * <p>Only eligible combinations are represented here, so the model is
 * never offered a combination whose evidence is too thin to
 * interpret.
 *
 * <p>All rating values are DERIVED COMBINATION METRICS. A derived
 * combination rating is the mean of the two primary Sabji dish
 * ratings within a single feedback submission. It is not a
 * customer-submitted overall meal rating, and the application does
 * not collect such a rating.
 *
 * @param combinationId           canonical identity of the combination
 * @param mealSession             the session this combination belongs to
 * @param canonicalSabjiOneDishId the lower primary dish ID in canonical order
 * @param canonicalSabjiOneDishName display name of the lower primary dish ID
 * @param canonicalSabjiTwoDishId the higher primary dish ID in canonical order
 * @param canonicalSabjiTwoDishName display name of the higher primary dish ID
 * @param menuOccurrences         distinct Menu records served this combination
 * @param feedbackSubmissions     distinct MealFeedback submissions
 * @param distinctCustomers       distinct customers behind those submissions
 * @param derivedRatingCount      number of valid derived combination ratings
 * @param derivedAverageRating    mean of the derived combination ratings
 * @param oneStarCount            derived ratings below 1.5
 * @param twoStarCount            derived ratings from 1.5 up to 2.5
 * @param threeStarCount          derived ratings from 2.5 up to 3.5
 * @param fourStarCount           derived ratings from 3.5 up to 4.5
 * @param fiveStarCount           derived ratings from 4.5 upwards
 * @param consistencyScore        normalized rating spread, or null when undefined
 * @param performanceClassification deterministic classification, or null
 * @param mealOptionBreakdown     supporting MealOption counts
 * @param mealOptionAverageDifference HALF minus FULL average, when both are evidenced
 * @param supportingDishVariations secondary supporting dish dimensions
 * @param dishSnapshot            JSON snapshot of the full composition
 * @param overallComments         overall meal comments for this combination
 * @param pairDishComments        dish-specific comments about the two Sabji dishes
 */
public record MenuCombinationAiContext(

        String combinationId,

        MealSession mealSession,

        Long canonicalSabjiOneDishId,

        String canonicalSabjiOneDishName,

        Long canonicalSabjiTwoDishId,

        String canonicalSabjiTwoDishName,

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

        String dishSnapshot,

        List<ProcessedFeedbackComment> overallComments,

        List<ProcessedFeedbackComment> pairDishComments
) {
}
