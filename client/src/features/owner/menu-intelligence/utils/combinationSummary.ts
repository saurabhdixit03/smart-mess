import type {
  MenuCombinationStatistics,
  PerformanceClassification,
} from "../types";

/**
 * The aggregated overview of every combination of the current filter.
 *
 * Every value is a sum of the values that the backend reported, so
 * the summary never contains a figure that is not present in the
 * underlying statistics.
 */
export type CombinationSummary = {
  combinationCount: number;
  totalMenuOccurrences: number;
  totalFeedbackSubmissions: number;
  totalDistinctCustomers: number;
  totalDerivedRatings: number;
  /**
   * The mean of the derived ratings of every combination, weighted by
   * the number of derived ratings behind each one.
   */
  averageDerivedRating: number | null;
};

/**
 * Aggregates the statistics of every combination.
 *
 * The average derived rating is weighted by the number of derived
 * ratings, so a combination with many ratings is not treated as equal
 * to a combination with only one. A mess without any derived rating
 * has no average, which is reported as null instead of zero.
 */
export function buildCombinationSummary(
  statistics: MenuCombinationStatistics[]
): CombinationSummary {
  let totalMenuOccurrences = 0;
  let totalFeedbackSubmissions = 0;
  let totalDistinctCustomers = 0;
  let totalDerivedRatings = 0;
  let weightedRatingTotal = 0;

  for (const entry of statistics) {
    totalMenuOccurrences += entry.menuOccurrences;
    totalFeedbackSubmissions += entry.feedbackSubmissions;
    totalDistinctCustomers += entry.distinctCustomers;
    totalDerivedRatings += entry.derivedRatingCount;

    if (
      entry.derivedAverageRating !== null &&
      entry.derivedRatingCount > 0
    ) {
      weightedRatingTotal +=
        entry.derivedAverageRating * entry.derivedRatingCount;
    }
  }

  return {
    combinationCount: statistics.length,
    totalMenuOccurrences,
    totalFeedbackSubmissions,
    totalDistinctCustomers,
    totalDerivedRatings,
    averageDerivedRating:
      totalDerivedRatings > 0
        ? weightedRatingTotal / totalDerivedRatings
        : null,
  };
}

/**
 * The number of combinations of every performance classification.
 *
 * The classification is a deterministic result of the recorded data,
 * so it is counted separately from the AI-generated suggestions.
 */
export type ClassificationCounts = {
  classification: PerformanceClassification;
  count: number;
}[];

/**
 * Counts the combinations of every performance classification.
 *
 * A combination without a classification is not counted, because the
 * backend did not classify it. Every classification that the backend
 * can report is always present, so the summary keeps a stable layout.
 */
export function countClassifications(
  statistics: MenuCombinationStatistics[]
): ClassificationCounts {
  const counts = new Map<PerformanceClassification, number>();

  for (const entry of statistics) {
    const classification = entry.performanceClassification;

    if (!classification) {
      continue;
    }

    counts.set(
      classification,
      (counts.get(classification) ?? 0) + 1
    );
  }

  return [...counts.entries()].map(
    ([classification, count]) => ({
      classification,
      count,
    })
  );
}
