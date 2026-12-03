package com.smartmess.backend.service.intelligence.combination;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;

/**
 * One dish-rating row together with the menu composition and
 * customer context required for menu combination analysis.
 *
 * The primary Sabji slot IDs describe the published menu rather
 * than the rated dishes, so a menu with an empty Sabji slot can be
 * excluded from combination analysis.
 */
public record CombinationObservation(

        Long mealFeedbackId,

        Long menuId,

        MealSession mealSession,

        Long customerId,

        MealOption mealOption,

        Long dishId,

        Integer rating,

        Long sabjiOneDishId,

        String sabjiOneDishName,

        Long sabjiTwoDishId,

        String sabjiTwoDishName,

        Long dalDishId,

        String dalDishName,

        Long riceDishId,

        String riceDishName,

        Long sweetDishId,

        String sweetDishName
) {

    /**
     * A primary combination requires two available Sabji dishes.
     */
    public boolean hasCompleteSabjiPair() {

        return sabjiOneDishId != null
                && sabjiTwoDishId != null
                && !sabjiOneDishId.equals(sabjiTwoDishId);
    }

    /**
     * Returns the canonical combination key for this observation.
     *
     * The two Sabji dish IDs are sorted numerically, so a published
     * pair is identified independently of the slot order.
     * The meal session is part of the key, so Lunch and Dinner are
     * always analysed as separate combinations.
     *
     * Dish IDs are the technical identity. Dish names are display
     * information only and are never part of the key.
     */
    public String combinationKey() {

        if (!hasCompleteSabjiPair()) {
            return null;
        }

        long lower = Math.min(sabjiOneDishId, sabjiTwoDishId);
        long upper = Math.max(sabjiOneDishId, sabjiTwoDishId);

        return mealSession.name() + "|" + lower + "|" + upper;
    }
}
