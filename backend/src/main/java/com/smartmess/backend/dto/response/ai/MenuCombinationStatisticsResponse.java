package com.smartmess.backend.dto.response.ai;

import java.util.List;

import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.intelligence.combination.PerformanceClassification;

/**
 * The analytical statistics of one menu combination over a
 * requested window.
 *
 * <p>All rating values are DERIVED COMBINATION METRICS. A derived
 * combination rating is the mean of the two primary Sabji dish
 * ratings within a single feedback submission. It is not a
 * customer-submitted overall meal rating, and the application does
 * not collect such a rating.
 *
 * <p>The counts are distinct counts. Menu occurrences, feedback
 * submissions and customers are each counted from distinct
 * identifiers, never from observation rows.
 *
 * <p>The comments are supporting evidence. The ratings remain the
 * primary evidence. An overall meal comment and a comment about one
 * of the two primary Sabji dishes are reported separately, so the
 * attribution of each comment is never lost. A comment about a
 * supporting dish such as Dal or Rice is not attributed to the
 * primary combination.
 */
public record MenuCombinationStatisticsResponse(

        String combinationSignature,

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

        List<MenuCombinationSupportingVariationResponse>
                supportingDishVariations,

        List<MenuCombinationCommentResponse> overallComments,

        List<MenuCombinationCommentResponse> pairDishComments,

        List<MenuCombinationMealOptionResponse> mealOptionBreakdown,

        Double mealOptionAverageDifference
) {
}
