package com.smartmess.backend.service.intelligence.combination;

import com.smartmess.backend.enums.MealSession;

/**
 * The current-versus-previous comparison of one menu combination.
 *
 * @param combinationKey     canonical identity of the combination
 * @param mealSession        the session this combination belongs to
 * @param sabjiOneDishName   display name of the lower primary dish ID
 * @param sabjiTwoDishName   display name of the higher primary dish ID
 * @param current            the current window statistics, or null
 *                           when the combination was not served
 * @param previous           the previous window statistics, or null
 *                           when the combination was not served
 * @param trend              IMPROVED, DECLINED, STABLE or
 *                           INSUFFICIENT_DATA
 */
public record MenuCombinationComparison(

        String combinationKey,

        MealSession mealSession,

        String sabjiOneDishName,

        String sabjiTwoDishName,

        MenuCombinationComparisonWindow current,

        MenuCombinationComparisonWindow previous,

        String trend
) {
}
