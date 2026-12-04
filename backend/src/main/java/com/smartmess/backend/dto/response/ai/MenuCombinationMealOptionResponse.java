package com.smartmess.backend.dto.response.ai;

import com.smartmess.backend.enums.MealOption;

/**
 * The supporting MealOption context of one menu combination.
 *
 * <p>The MealOption is a supporting dimension. It never contributes
 * to the identity or the eligibility of a primary combination, and it
 * never splits a combination into separate HALF and FULL
 * combinations.
 *
 * @param mealOption          the meal option
 * @param feedbackSubmissions distinct MealFeedback submissions made
 *                             with this meal option
 */
public record MenuCombinationMealOptionResponse(

        MealOption mealOption,

        long feedbackSubmissions
) {
}
