package com.smartmess.backend.service.intelligence.combination;

import com.smartmess.backend.enums.MealSession;

/**
 * One customer comment together with its feedback-to-menu linkage.
 *
 * A null commentedDishId identifies an overall meal comment.
 * A non-null commentedDishId identifies a dish-specific comment.
 */
public record CombinationComment(

        Long mealFeedbackId,

        Long menuId,

        MealSession mealSession,

        Long customerId,

        Long commentedDishId,

        String comment
) {

    /**
     * An overall meal comment is not attached to a specific dish.
     */
    public boolean isOverallComment() {

        return commentedDishId == null;
    }
}
