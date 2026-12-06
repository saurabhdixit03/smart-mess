import {
  BarChart3,
  MessageSquareText,
  Star,
  Users,
  Utensils,
} from "lucide-react";

import ClassificationBadge from "./ClassificationBadge";

import {
  formatDerivedRating,
  formatMealSession,
  formatStatisticsCombinationName,
} from "../utils";

import type { MenuCombinationStatistics } from "../types";

type CombinationOverviewTableProps = {
  statistics: MenuCombinationStatistics[];
  loading: boolean;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The compact overview of every combination.
 *
 * The overview shows the recorded figures of each combination in a
 * single scannable row. The full evidence of a combination stays
 * available in the detail view, so the overview never has to repeat
 * the distribution, the supporting dishes and the comments.
 */
export default function CombinationOverviewTable({
  statistics,
  loading,
}: CombinationOverviewTableProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination overview...
        </p>
      </div>
    );
  }

  if (statistics.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-10 text-center">
        <BarChart3
          size={26}
          className="mx-auto mb-3 text-[var(--color-text-secondary)]"
          aria-hidden="true"
        />

        <p className="text-sm font-semibold text-[var(--color-text)]">
          No combination statistics
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          No combination was served within the selected window and
          session.
        </p>
      </div>
    );
  }

  return (
    <div className="overflow-hidden rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]">
      <div className="overflow-x-auto">
        <table className="w-full min-w-[46rem] border-collapse text-left">
          <caption className="sr-only">
            Recorded statistics of every menu combination, with the
            derived rating, the number of servings, the number of
            feedback submissions and the number of distinct customers.
          </caption>

          <thead>
            <tr className="border-b border-[var(--color-border)] bg-[var(--color-surface-hover)]/40">
              <th
                scope="col"
                className="px-4 py-3 text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                Combination
              </th>

              <th
                scope="col"
                className="px-4 py-3 text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                Classification
              </th>

              <th
                scope="col"
                className="px-4 py-3 text-right text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                <span className="inline-flex items-center gap-1.5">
                  <Star size={13} aria-hidden="true" />
                  Rating
                </span>
              </th>

              <th
                scope="col"
                className="px-4 py-3 text-right text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                <span className="inline-flex items-center gap-1.5">
                  <Utensils size={13} aria-hidden="true" />
                  Servings
                </span>
              </th>

              <th
                scope="col"
                className="px-4 py-3 text-right text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                <span className="inline-flex items-center gap-1.5">
                  <MessageSquareText size={13} aria-hidden="true" />
                  Feedback
                </span>
              </th>

              <th
                scope="col"
                className="px-4 py-3 text-right text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
              >
                <span className="inline-flex items-center gap-1.5">
                  <Users size={13} aria-hidden="true" />
                  Customers
                </span>
              </th>
            </tr>
          </thead>

          <tbody>
            {statistics.map((entry) => (
              <tr
                key={`${entry.combinationSignature}-${entry.mealSession}`}
                className="border-b border-[var(--color-border)] last:border-b-0"
              >
                <th
                  scope="row"
                  className="px-4 py-3 text-left font-normal"
                >
                  <span className="block break-words text-sm font-semibold text-[var(--color-text)]">
                    {formatStatisticsCombinationName(entry)}
                  </span>

                  <span className="mt-0.5 block text-xs text-[var(--color-text-secondary)]">
                    {formatMealSession(entry.mealSession)} session
                  </span>
                </th>

                <td className="px-4 py-3">
                  <ClassificationBadge
                    classification={entry.performanceClassification}
                  />
                </td>

                <td className="px-4 py-3 text-right text-sm font-semibold tabular-nums text-[var(--color-text)]">
                  {formatDerivedRating(entry.derivedAverageRating)}
                </td>

                <td className="px-4 py-3 text-right text-sm tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.menuOccurrences)}
                </td>

                <td className="px-4 py-3 text-right text-sm tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.feedbackSubmissions)}
                </td>

                <td className="px-4 py-3 text-right text-sm tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.distinctCustomers)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <p className="border-t border-[var(--color-border)] px-4 py-3 text-xs leading-5 text-[var(--color-text-secondary)]">
        A derived combination rating is the mean of the two primary
        Sabji ratings within a single feedback submission. It is not a
        customer-submitted overall meal rating. The classification is
        derived from these recorded ratings and is not generated by AI.
      </p>
    </div>
  );
}
