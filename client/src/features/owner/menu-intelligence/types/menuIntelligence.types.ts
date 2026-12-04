import type { MealSession } from "@/features/owner/settings/types";

export type { MealSession };

export interface DishIntelligence {
  dishId: number;
  dishName: string;
  active: boolean;
  totalRatings: number;
  averageRating: number | null;
  oneStarCount: number;
  twoStarCount: number;
  threeStarCount: number;
  fourStarCount: number;
  fiveStarCount: number;
  totalComments: number;
  aiSuggestion: DishAiSuggestion | null;
}

export interface DishAiSuggestion {
  observation: string;
  recommendation: string;
  priority: SuggestionPriority;
}

export type SuggestionPriority = "HIGH" | "MEDIUM" | "LOW";

export interface MenuIntelligenceSuggestion {
  dishName: string | null;
  observation: string;
  recommendation: string;
  priority: SuggestionPriority;
}

export interface MenuIntelligenceAnalysis {
  periodStart: string;
  periodEnd: string;
  completedAt: string;
  suggestionCount: number;
}

export interface MenuIntelligenceOverview {
  analysis: MenuIntelligenceAnalysis | null;
  suggestions: MenuIntelligenceSuggestion[];
}

/**
 * The analysis run statuses that can be reported for a completed run.
 */
export type AnalysisRunStatus =
  | "IN_PROGRESS"
  | "SUCCESS"
  | "INSUFFICIENT_DATA"
  | "FAILED";

/**
 * The independent intelligence categories of an analysis run.
 */
export type IntelligenceCategory =
  | "DISH"
  | "OVERALL_MEAL"
  | "MENU_COMBINATION";

/**
 * The outcome of one intelligence category.
 *
 * A category that was eligible and analysed successfully is
 * distinguishable from a category that never had sufficient evidence.
 */
export type IntelligenceCategoryOutcome =
  | "ELIGIBLE"
  | "INELIGIBLE"
  | "NOT_EVALUATED";

export interface IntelligenceCategoryStatus {
  category: IntelligenceCategory;
  status: IntelligenceCategoryOutcome;
  skipReason: string | null;
  explanation: string;
}

/**
 * The per-category status of the latest terminal analysis run.
 */
export interface MenuIntelligenceCategoryStatusResponse {
  runStatus: AnalysisRunStatus | null;
  periodStart: string | null;
  periodEnd: string | null;
  completedAt: string | null;
  categories: IntelligenceCategoryStatus[];
}

/**
 * The deterministic performance classification of a combination.
 */
export type PerformanceClassification =
  | "CONSISTENTLY_POPULAR"
  | "GENERALLY_POPULAR_BUT_INCONSISTENT"
  | "CONSISTENTLY_POOR"
  | "MIXED_OR_INCONCLUSIVE";

/**
 * The meal options that a combination was served with.
 */
export type MealOption = "HALF" | "FULL";

/**
 * One supporting dish observed within a primary Sabji combination.
 */
export interface MenuCombinationSupportingVariation {
  slot: string;
  dishId: number | null;
  dishName: string | null;
  menuOccurrences: number;
}

/**
 * One customer comment that supports a menu combination.
 */
export interface MenuCombinationComment {
  text: string;
  occurrences: number;
}

/**
 * The supporting MealOption context of one menu combination.
 */
export interface MenuCombinationMealOption {
  mealOption: MealOption;
  feedbackSubmissions: number;
}

/**
 * One persisted menu combination suggestion with its evidence
 * snapshot.
 */
export interface MenuCombinationSuggestion {
  combinationSignature: string;
  mealSession: MealSession;
  sabjiOneDishId: number | null;
  sabjiOneDishName: string | null;
  sabjiTwoDishId: number | null;
  sabjiTwoDishName: string | null;
  originalSlots: MenuCombinationOriginalSlotRoles | null;
  observation: string;
  recommendation: string;
  priority: SuggestionPriority;
  periodStart: string;
  periodEnd: string;
  dishSnapshot: string;
}

/**
 * The original Sabji slot roles as they were observed.
 */
export interface MenuCombinationOriginalSlotRoles {
  sabjiOne: MenuCombinationSlotDish | null;
  sabjiTwo: MenuCombinationSlotDish | null;
}

/**
 * One dish as it was placed in an original menu slot.
 */
export interface MenuCombinationSlotDish {
  dishId: number | null;
  dishName: string | null;
}

/**
 * The analytical statistics of one menu combination.
 */
export interface MenuCombinationStatistics {
  combinationSignature: string;
  mealSession: MealSession;
  sabjiOneDishId: number | null;
  sabjiOneDishName: string | null;
  sabjiTwoDishId: number | null;
  sabjiTwoDishName: string | null;
  menuOccurrences: number;
  feedbackSubmissions: number;
  distinctCustomers: number;
  derivedRatingCount: number;
  derivedAverageRating: number | null;
  oneStarCount: number;
  twoStarCount: number;
  threeStarCount: number;
  fourStarCount: number;
  fiveStarCount: number;
  consistencyScore: number | null;
  performanceClassification: PerformanceClassification | null;
  supportingDishVariations: MenuCombinationSupportingVariation[];
  overallComments: MenuCombinationComment[];
  pairDishComments: MenuCombinationComment[];
  mealOptionBreakdown: MenuCombinationMealOption[];
  mealOptionAverageDifference: number | null;
}

/**
 * One monthly bucket of the historical performance of a combination.
 *
 * Only months that contain data are returned, so a missing month is
 * never reported as a zero value.
 */
export interface MenuCombinationHistory {
  combinationSignature: string;
  mealSession: MealSession;
  month: string;
  menuOccurrences: number;
  feedbackSubmissions: number;
  derivedRatingCount: number;
  derivedAverageRating: number | null;
  oneStarCount: number;
  twoStarCount: number;
  threeStarCount: number;
  fourStarCount: number;
  fiveStarCount: number;
}

/**
 * The current-versus-previous comparison of one combination.
 */
export interface MenuCombinationComparison {
  combinationSignature: string;
  mealSession: MealSession;
  sabjiOneDishName: string | null;
  sabjiTwoDishName: string | null;
  currentPeriod: MenuCombinationWindowStatistics | null;
  previousPeriod: MenuCombinationWindowStatistics | null;
  trend: MenuCombinationTrend;
}

/**
 * The statistics of one comparison window.
 */
export interface MenuCombinationWindowStatistics {
  menuOccurrences: number;
  feedbackSubmissions: number;
  derivedRatingCount: number;
  derivedAverageRating: number | null;
}

/**
 * The trend between the current and the previous analysis window.
 *
 * A trend is never reported when either window has no evidence.
 */
export type MenuCombinationTrend =
  | "IMPROVED"
  | "DECLINED"
  | "STABLE"
  | "INSUFFICIENT_DATA";

/**
 * The meal session filter applied to the combination intelligence.
 */
export type MealSessionFilter = MealSession | "ALL";

/**
 * The number of calendar months included in the historical window.
 */
export type HistoryMonths = 6 | 12 | 24;

// Legacy analytics types retained for backward compatibility.
export interface DishRatingAnalytics {
  dishName: string;
  totalRatings: number;
  averageRating: number;
  oneStarCount: number;
  twoStarCount: number;
  threeStarCount: number;
  fourStarCount: number;
  fiveStarCount: number;
}

export interface DishFeedbackAnalytics {
  dishName: string;
  totalComments: number;
}
