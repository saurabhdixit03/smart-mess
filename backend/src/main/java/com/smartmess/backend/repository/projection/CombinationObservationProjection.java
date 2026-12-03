package com.smartmess.backend.repository.projection;

import java.time.LocalDate;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;

/**
 * One dish-rating row together with the menu composition and
 * customer context required for menu combination analysis.
 *
 * The primary Sabji slot IDs are read from the Menu entity rather
 * than from the rated dishes, because an empty Sabji slot is a
 * property of the published menu.
 */
public interface CombinationObservationProjection {

    Long getMealFeedbackId();

    Long getMenuId();

    LocalDate getMenuDate();

    MealSession getMealSession();

    Long getCustomerId();

    MealOption getMealOption();

    Long getDishId();

    String getDishName();

    Integer getRating();

    Long getSabjiOneDishId();

    String getSabjiOneDishName();

    Long getSabjiTwoDishId();

    String getSabjiTwoDishName();

    Long getDalDishId();

    String getDalDishName();

    Long getRiceDishId();

    String getRiceDishName();

    Long getSweetDishId();

    String getSweetDishName();
}
