package com.smartmess.backend.service.intelligence.combination;

/**
 * The statistics of one comparison window.
 *
 * @param menuOccurrences      distinct Menu records in the window
 * @param feedbackSubmissions  distinct MealFeedback submissions
 * @param derivedRatingCount   number of valid derived ratings
 * @param derivedAverageRating mean of the derived ratings
 */
public record MenuCombinationComparisonWindow(

        long menuOccurrences,

        long feedbackSubmissions,

        long derivedRatingCount,

        Double derivedAverageRating
) {
}
