import {
  BarChart3,
  MessageSquareText,
  Star,
  Users,
  Utensils,
} from "lucide-react";

import ClassificationBadge from "./ClassificationBadge";

import {
  formatConsistency,
  formatDerivedRating,
  formatMealSession,
  formatStatisticsCombinationName,
} from "../utils";

import type { MenuCombinationStatistics } from "../types";

type CombinationAnalyticsCardsProps = {
  statistics: MenuCombinationStatistics[];
  loading: boolean;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * One compact analytical card of a combination.
 *
 * The card shows the recorded figures of one combination, so the
 * combinations can be compared as a grid instead of being read as
 * one long table.
 */
function CombinationAnalyticsCard({
  entry,
}: {
  entry: MenuCombinationStatistics;
}) {
  const distributionTotal = entry.derivedRatingCount;

  return (
    <article className="flex min-w-0 flex-col gap-3 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4">
      <div className="flex items-start justify-between gap-2">
        <div className="flex min-w-0 items-start gap-2.5">
          <span
            aria-hidden="true"
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
          >
            <Utensils size={15} />
          </span>

          <div className="min-w-0">
            <h4 className="break-words text-sm font-semibold leading-5 text-[var(--color-text)]">
              {formatStatisticsCombinationName(entry)}
            </h4>

            <p className="mt-0.5 text-xs text-[var(--color-text-secondary)]">
              {formatMealSession(entry.mealSession)} session
            </p>
          </div>
        </div>

        <ClassificationBadge
          classification={entry.performanceClassification}
        />
      </div>

      <div className="grid grid-cols-2 gap-2">
        <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-2.5">
          <p className="flex items-center gap-1 text-[11px] text-[var(--color-text-secondary)]">
            <Star size={11} aria-hidden="true" />
            Derived rating
          </p>

          <p className="mt-0.5 text-base font-bold tabular-nums text-[var(--color-text)]">
            {formatDerivedRating(entry.derivedAverageRating)}
          </p>
        </div>

        <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-2.5">
          <p className="flex items-center gap-1 text-[11px] text-[var(--color-text-secondary)]">
            <Utensils size={11} aria-hidden="true" />
            Servings
          </p>

          <p className="mt-0.5 text-base font-bold tabular-nums text-[var(--color-text)]">
            {numberFormat.format(entry.menuOccurrences)}
          </p>
        </div>

        <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-2.5">
          <p className="flex items-center gap-1 text-[11px] text-[var(--color-text-secondary)]">
            <MessageSquareText size={11} aria-hidden="true" />
            Feedback
          </p>

          <p className="mt-0.5 text-base font-bold tabular-nums text-[var(--color-text)]">
            {numberFormat.format(entry.feedbackSubmissions)}
          </p>
        </div>

        <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-2.5">
          <p className="flex items-center gap-1 text-[11px] text-[var(--color-text-secondary)]">
            <Users size={11} aria-hidden="true" />
            Customers
          </p>

          <p className="mt-0.5 text-base font-bold tabular-nums text-[var(--color-text)]">
            {numberFormat.format(entry.distinctCustomers)}
          </p>
        </div>
      </div>

      {distributionTotal > 0 && (
        <div>
          <div className="flex items-center justify-between gap-2 text-[11px]">
            <span className="text-[var(--color-text-secondary)]">
              Consistency
            </span>

            <span className="font-semibold tabular-nums text-[var(--color-text)]">
              {formatConsistency(entry.consistencyScore)}
            </span>
          </div>

          <div
            aria-hidden="true"
            className="mt-1.5 flex h-1.5 overflow-hidden rounded-full bg-[var(--color-surface-hover)]"
          >
            {[
              { count: entry.oneStarCount, color: "var(--color-danger)" },
              { count: entry.twoStarCount, color: "var(--color-warning)" },
              {
                count: entry.threeStarCount,
                color: "var(--color-text-secondary)",
              },
              { count: entry.fourStarCount, color: "var(--color-success)" },
              { count: entry.fiveStarCount, color: "var(--color-primary)" },
            ].map((bucket, index) =>
              bucket.count > 0 ? (
                <span
                  key={index}
                  style={{
                    width: `${(bucket.count / distributionTotal) * 100}%`,
                    backgroundColor: bucket.color,
                  }}
                />
              ) : null
            )}
          </div>

          <p className="mt-1 text-[11px] leading-4 text-[var(--color-text-secondary)]">
            {numberFormat.format(distributionTotal)} derived ratings
          </p>
        </div>
      )}
    </article>
  );
}

/**
 * The compact analytical cards of every combination.
 *
 * The grid keeps the combinations comparable, so the dashboard shows
 * the shape of the data without a long table.
 */
export default function CombinationAnalyticsCards({
  statistics,
  loading,
}: CombinationAnalyticsCardsProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination analytics...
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
    <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-3">
      {statistics.map((entry) => (
        <CombinationAnalyticsCard
          key={`${entry.combinationSignature}-${entry.mealSession}`}
          entry={entry}
        />
      ))}
    </div>
  );
}
