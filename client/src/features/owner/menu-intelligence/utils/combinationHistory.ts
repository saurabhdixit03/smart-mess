import { formatHistoryMonth, formatMealSession } from "./combinationFormat";

import type { MenuCombinationHistory } from "../types";

/**
 * One series of a single combination.
 *
 * The backend reports only the months that contain data, so the
 * series is never padded with zero months. A missing month is a gap
 * in the line, not a zero value.
 */
export type HistorySeries = {
  combinationSignature: string;
  mealSession: MenuCombinationHistory["mealSession"];
  label: string;
  points: {
    month: string;
    label: string;
    menuOccurrences: number;
    feedbackSubmissions: number;
    derivedRatingCount: number;
    derivedAverageRating: number | null;
  }[];
};

/**
 * Groups the monthly history by combination.
 *
 * A combination keeps its own month series, so the chart never mixes
 * the months of two different combinations and never invents a month
 * that the backend did not report.
 *
 * The Lunch and the Dinner session of the same pair are separate
 * series, because they are separate analytical contexts.
 */
export function buildHistorySeries(
  history: MenuCombinationHistory[]
): HistorySeries[] {
  const series = new Map<string, HistorySeries>();

  for (const entry of history) {
    const key = `${entry.combinationSignature}|${entry.mealSession}`;

    let current = series.get(key);

    if (!current) {
      current = {
        combinationSignature: entry.combinationSignature,
        mealSession: entry.mealSession,
        label: `${entry.combinationSignature} (${formatMealSession(
          entry.mealSession
        )})`,
        points: [],
      };

      series.set(key, current);
    }

    current.points.push({
      month: entry.month,
      label: formatHistoryMonth(entry.month),
      menuOccurrences: entry.menuOccurrences,
      feedbackSubmissions: entry.feedbackSubmissions,
      derivedRatingCount: entry.derivedRatingCount,
      derivedAverageRating: entry.derivedAverageRating,
    });
  }

  return [...series.values()];
}
