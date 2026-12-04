import { resolveSavedAnalysisPeriod as resolveSettingsAnalysisPeriod } from "@/features/owner/settings/utils";

import type {
  AnalysisRunStatus,
  HistoryMonths,
  IntelligenceCategory,
  IntelligenceCategoryOutcome,
  MealSession,
  MealSessionFilter,
  MenuCombinationComparison,
  MenuCombinationStatistics,
  MenuCombinationSuggestion,
  MenuCombinationTrend,
  PerformanceClassification,
} from "../types";

/**
 * The display label of a meal session.
 */
export function formatMealSession(
  session: MealSession | null | undefined
): string {
  if (session === "LUNCH") {
    return "Lunch";
  }

  if (session === "DINNER") {
    return "Dinner";
  }

  return "All sessions";
}

/**
 * The display label of a meal session filter.
 */
export function formatMealSessionFilter(
  filter: MealSessionFilter
): string {
  if (filter === "ALL") {
    return "All";
  }

  return formatMealSession(filter);
}

/**
 * The display name of a combination.
 *
 * The primary pair is exposed in canonical sorted order, which is not
 * the original Sabji slot order.
 */
export function formatCombinationName(
  firstName: string | null | undefined,
  secondName: string | null | undefined
): string {
  const first = firstName?.trim() ?? "";
  const second = secondName?.trim() ?? "";

  if (first && second) {
    return `${first} + ${second}`;
  }

  return first || second || "Unknown combination";
}

/**
 * The display name of a combination from its statistics.
 */
export function formatStatisticsCombinationName(
  statistics: MenuCombinationStatistics
): string {
  return formatCombinationName(
    statistics.sabjiOneDishName,
    statistics.sabjiTwoDishName
  );
}

/**
 * The display name of a combination from its comparison.
 */
export function formatComparisonCombinationName(
  comparison: MenuCombinationComparison
): string {
  return formatCombinationName(
    comparison.sabjiOneDishName,
    comparison.sabjiTwoDishName
  );
}

/**
 * The display name of a combination from its suggestion.
 *
 * The primary pair is exposed in canonical sorted order, which is not
 * the original Sabji slot order.
 */
export function formatSuggestionCombinationName(
  suggestion: MenuCombinationSuggestion
): string {
  return formatCombinationName(
    suggestion.sabjiOneDishName,
    suggestion.sabjiTwoDishName
  );
}

/**
 * The short label of a historical month.
 *
 * The backend reports a month as "YYYY-MM". Only months that contain
 * data are reported, so a missing month is a gap rather than a zero.
 */
export function formatHistoryMonth(month: string): string {
  const match = /^(\d{4})-(\d{2})$/.exec(month);

  if (!match) {
    return month;
  }

  const year = Number(match[1]);
  const monthNumber = Number(match[2]);

  if (monthNumber < 1 || monthNumber > 12) {
    return month;
  }

  const date = new Date(Date.UTC(year, monthNumber - 1, 1));

  if (Number.isNaN(date.getTime())) {
    return month;
  }

  return date.toLocaleDateString("en-IN", {
    month: "short",
    year: "2-digit",
    timeZone: "UTC",
  });
}

/**
 * Formats a derived average rating.
 *
 * A derived combination rating is the mean of the two primary Sabji
 * ratings within a single feedback submission. It is not a
 * customer-submitted overall meal rating.
 */
export function formatDerivedRating(
  averageRating: number | null | undefined
): string {
  if (averageRating === null || averageRating === undefined) {
    return "—";
  }

  return averageRating.toFixed(2);
}

/**
 * Formats a normalized consistency score.
 */
export function formatConsistency(
  consistencyScore: number | null | undefined
): string {
  if (consistencyScore === null || consistencyScore === undefined) {
    return "—";
  }

  return `${Math.round(consistencyScore * 100)}%`;
}

/**
 * The display label of a performance classification.
 */
export function formatPerformanceClassification(
  classification: PerformanceClassification | null | undefined
): string {
  switch (classification) {
    case "CONSISTENTLY_POPULAR":
      return "Consistently popular";

    case "GENERALLY_POPULAR_BUT_INCONSISTENT":
      return "Popular but inconsistent";

    case "CONSISTENTLY_POOR":
      return "Consistently poor";

    case "MIXED_OR_INCONCLUSIVE":
      return "Mixed or inconclusive";

    default:
      return "Not classified";
  }
}

/**
 * The display label of a comparison trend.
 *
 * A trend of INSUFFICIENT_DATA means that one of the two windows had
 * no evidence, so no trend could be determined.
 */
export function formatTrend(trend: MenuCombinationTrend): string {
  switch (trend) {
    case "IMPROVED":
      return "Improved";

    case "DECLINED":
      return "Declined";

    case "STABLE":
      return "Stable";

    case "INSUFFICIENT_DATA":
      return "Not enough data";

    default:
      return "Unknown";
  }
}

/**
 * Whether a trend has enough evidence to be shown.
 */
export function hasTrendEvidence(
  trend: MenuCombinationTrend
): boolean {
  return trend !== "INSUFFICIENT_DATA";
}

/**
 * The direction of a trend, used for the visual treatment.
 *
 * A trend without evidence has no direction, because a direction
 * would imply a movement that was never measured.
 */
export type TrendDirection = "up" | "down" | "flat" | "none";

export function getTrendDirection(
  trend: MenuCombinationTrend
): TrendDirection {
  switch (trend) {
    case "IMPROVED":
      return "up";

    case "DECLINED":
      return "down";

    case "STABLE":
      return "flat";

    default:
      return "none";
  }
}

/**
 * The display label of an analysis run status.
 */
export function formatRunStatus(
  status: AnalysisRunStatus | null | undefined
): string {
  switch (status) {
    case "SUCCESS":
      return "Analysis complete";

    case "INSUFFICIENT_DATA":
      return "Not enough data";

    case "FAILED":
      return "Analysis failed";

    case "IN_PROGRESS":
      return "Analysis in progress";

    default:
      return "No analysis yet";
  }
}

/**
 * The display label of an intelligence category.
 */
export function formatIntelligenceCategory(
  category: IntelligenceCategory
): string {
  switch (category) {
    case "DISH":
      return "Dish Intelligence";

    case "OVERALL_MEAL":
      return "Overall Meal Intelligence";

    case "MENU_COMBINATION":
      return "Menu Combination Intelligence";

    default:
      return category;
  }
}

/**
 * The display label of an intelligence category status.
 */
export function formatCategoryStatus(
  status: IntelligenceCategoryOutcome
): string {
  switch (status) {
    case "ELIGIBLE":
      return "Analysed";

    case "INELIGIBLE":
      return "Skipped";

    case "NOT_EVALUATED":
      return "Not evaluated";

    default:
      return status;
  }
}

/**
 * Whether a category was actually analysed.
 */
export function isCategoryAnalysed(
  status: IntelligenceCategoryOutcome
): boolean {
  return status === "ELIGIBLE";
}

/**
 * The available historical window lengths.
 */
export const HISTORY_MONTH_OPTIONS: readonly HistoryMonths[] = [
  6, 12, 24,
];

/**
 * The available meal session filters.
 */
export const MEAL_SESSION_FILTER_OPTIONS: readonly MealSessionFilter[] =
  ["ALL", "LUNCH", "DINNER"];

/**
 * The number of calendar months included in the historical window.
 */
export const DEFAULT_HISTORY_MONTHS: HistoryMonths = 6;

/**
 * The total of the five derived rating distribution buckets.
 *
 * The buckets are mutually exclusive and exhaustive, so the total is
 * always the number of derived ratings.
 */
export function totalRatingDistribution(
  oneStarCount: number,
  twoStarCount: number,
  threeStarCount: number,
  fourStarCount: number,
  fiveStarCount: number
): number {
  return (
    oneStarCount +
    twoStarCount +
    threeStarCount +
    fourStarCount +
    fiveStarCount
  );
}

/**
 * The resolved saved analysis period of a mess.
 *
 * A mess without a saved preference uses the default of seven days.
 * The resolution itself lives in the settings feature, because the
 * saved preference is a settings value.
 */
export function resolveSavedAnalysisPeriod(
  analysisPeriodDays: number | null | undefined
): number {
  return resolveSettingsAnalysisPeriod(analysisPeriodDays);
}
