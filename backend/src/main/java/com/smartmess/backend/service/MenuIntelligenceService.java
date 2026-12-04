package com.smartmess.backend.service;

import java.util.List;

import com.smartmess.backend.dto.response.DishFeedbackAnalyticsResponse;
import com.smartmess.backend.dto.response.DishIntelligenceResponse;
import com.smartmess.backend.dto.response.DishRatingAnalyticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationComparisonResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationHistoryResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationStatisticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceCategoryStatusResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceOverviewResponse;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;

public interface MenuIntelligenceService {

    List<DishRatingAnalyticsResponse> getDishRatingAnalytics();

    List<DishFeedbackAnalyticsResponse> getDishFeedbackAnalytics();

    List<DishIntelligenceResponse> getDishIntelligence();

    MenuIntelligenceContext buildIntelligenceContext();

    MenuIntelligenceOverviewResponse getIntelligenceOverview();

    /**
     * Retrieves the persisted menu combination suggestions of the
     * latest successful analysis run.
     *
     * @param mealSession an optional meal session filter
     */
    List<MenuCombinationSuggestionResponse> getCombinationSuggestions(
            MealSession mealSession);

    /**
     * Retrieves the per-category status of the latest terminal
     * analysis run.
     */
    MenuIntelligenceCategoryStatusResponse getCategoryStatuses();

    /**
     * Retrieves the historical statistics of the menu combinations.
     *
     * @param mealSession an optional meal session filter
     * @param months      the number of calendar months to include
     */
    List<MenuCombinationStatisticsResponse> getCombinationStatistics(
            MealSession mealSession,
            Integer months);

    /**
     * Retrieves the monthly history of the menu combinations.
     *
     * @param mealSession an optional meal session filter
     * @param months      the number of calendar months to include
     */
    List<MenuCombinationHistoryResponse> getCombinationHistory(
            MealSession mealSession,
            Integer months);

    /**
     * Retrieves the current-versus-previous comparison of the menu
     * combinations.
     *
     * @param mealSession an optional meal session filter
     */
    List<MenuCombinationComparisonResponse> getCombinationComparison(
            MealSession mealSession);
}
