package com.smartmess.backend.repository.projection;

import java.time.LocalDate;

import com.smartmess.backend.enums.MealSession;

/**
 * One customer comment together with its feedback-to-menu linkage.
 *
 * Comments are read directly from MealFeedback rather than from
 * DishFeedbackRating rows, so an overall comment is never lost when
 * the feedback does not produce dish rating rows.
 *
 * A null commentedDishId identifies an overall meal comment.
 */
public interface CombinationCommentProjection {

    Long getMealFeedbackId();

    Long getMenuId();

    LocalDate getMenuDate();

    MealSession getMealSession();

    Long getCustomerId();

    Long getCommentedDishId();

    String getCommentedDishName();

    String getComment();
}
