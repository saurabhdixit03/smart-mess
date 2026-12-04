
import api from "@/lib/api";
import type { ApiResponse } from "@/features/auth/types/auth.types";
import { MENU_INTELLIGENCE_API_ENDPOINT } from "../constants";

import type {
  DishIntelligence,
  DishRatingAnalytics,
  DishFeedbackAnalytics,
  MenuIntelligenceOverview,
  MenuIntelligenceCategoryStatusResponse,
  MenuCombinationSuggestion,
  MenuCombinationStatistics,
  MenuCombinationHistory,
  MenuCombinationComparison,
  HistoryMonths,
  MealSessionFilter,
} from "../types";

/**
 * Builds the optional query parameters of a combination request.
 *
 * An absent parameter is omitted entirely, so the backend applies
 * its own default. The meal session filter is only sent when a
 * specific session was selected, because the backend treats a missing
 * parameter as "every session".
 */
function buildCombinationQuery(
  mealSession?: MealSessionFilter,
  months?: HistoryMonths
): string {
  const params = new URLSearchParams();

  if (mealSession && mealSession !== "ALL") {
    params.append("mealSession", mealSession);
  }

  if (months !== undefined) {
    params.append("months", String(months));
  }

  const query = params.toString();

  return query.length > 0 ? `?${query}` : "";
}

export const menuIntelligenceApi = {
  getDishes() {
    return api.get<DishIntelligence[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/dishes`
    );
  },

  getDishRatings() {
    return api.get<DishRatingAnalytics[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/dish-ratings`
    );
  },

  getDishFeedback() {
    return api.get<DishFeedbackAnalytics[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/dish-feedback`
    );
  },

  getOverview() {
    return api.get<MenuIntelligenceOverview>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/overview`
    );
  },

  /**
   * Retrieves the per-category status of the latest terminal run.
   */
  getCategoryStatuses() {
    return api.get<MenuIntelligenceCategoryStatusResponse>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/categories`
    );
  },

  /**
   * Retrieves the persisted combination suggestions of the latest
   * successful run.
   */
  getCombinationSuggestions(mealSession?: MealSessionFilter) {
    return api.get<MenuCombinationSuggestion[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/combinations${buildCombinationQuery(
        mealSession
      )}`
    );
  },

  /**
   * Retrieves the historical statistics of the combinations.
   */
  getCombinationStatistics(
    mealSession?: MealSessionFilter,
    months?: HistoryMonths
  ) {
    return api.get<MenuCombinationStatistics[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/combinations/statistics${buildCombinationQuery(
        mealSession,
        months
      )}`
    );
  },

  /**
   * Retrieves the monthly history of the combinations.
   */
  getCombinationHistory(
    mealSession?: MealSessionFilter,
    months?: HistoryMonths
  ) {
    return api.get<MenuCombinationHistory[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/combinations/history${buildCombinationQuery(
        mealSession,
        months
      )}`
    );
  },

  /**
   * Retrieves the current-versus-previous comparison of the
   * combinations.
   */
  getCombinationComparison(mealSession?: MealSessionFilter) {
    return api.get<MenuCombinationComparison[]>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/combinations/comparison${buildCombinationQuery(
        mealSession
      )}`
    );
  },

  /**
   * Runs a menu intelligence analysis.
   *
   * The period days are a one-time override. They are never persisted
   * as the saved owner preference.
   */
  analyzeMenuIntelligence(periodDays?: number) {
    const query =
      periodDays === undefined ? "" : `?periodDays=${periodDays}`;

    return api.post<ApiResponse<null>>(
      `${MENU_INTELLIGENCE_API_ENDPOINT}/analyze${query}`
    );
  },
};
