import {
  ArrowDownRight,
  ArrowUpRight,
  Equal,
  Minus,
} from "lucide-react";

import {
  formatComparisonCombinationName,
  formatDerivedRating,
  formatMealSession,
  formatTrend,
  getTrendDirection,
  hasTrendEvidence,
} from "../utils";

import type {
  MenuCombinationComparison,
  MenuCombinationWindowStatistics,
} from "../types";

type CombinationComparisonPanelProps = {
  comparison: MenuCombinationComparison[];
  loading: boolean;
  analysisPeriodDays: number | null;
};

const numberFormat = new Intl.NumberFormat("en-IN");

function getTrendStyles(
  trend: MenuCombinationComparison["trend"]
): string {
  switch (getTrendDirection(trend)) {
    case "up":
      return "border-green-200 bg-green-50 text-green-700";

    case "down":
      return "border-red-200 bg-red-50 text-red-700";

    case "flat":
      return "border-[var(--color-border)] bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]";

    default:
      return "border-[var(--color-border)] bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]";
  }
}

function getTrendIcon(trend: MenuCombinationComparison["trend"]) {
  switch (getTrendDirection(trend)) {
    case "up":
      return ArrowUpRight;

    case "down":
      return ArrowDownRight;

    case "flat":
      return Equal;

    default:
      return Minus;
  }
}

function WindowSummary({
  title,
  statistics,
}: {
  title: string;
  statistics: MenuCombinationWindowStatistics | null;
}) {
  if (!statistics) {
    return (
      <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
        <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
          {title}
        </p>

        <p className="mt-2 text-sm text-[var(--color-text-secondary)]">
          No data
        </p>
      </div>
    );
  }

  return (
    <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
      <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
        {title}
      </p>

      <div className="mt-2 space-y-1">
        <div className="flex items-center justify-between gap-3 text-xs">
          <span className="text-[var(--color-text-secondary)]">
            Derived rating
          </span>

          <span className="font-medium tabular-nums text-[var(--color-text)]">
            {formatDerivedRating(statistics.derivedAverageRating)}
          </span>
        </div>

        <div className="flex items-center justify-between gap-3 text-xs">
          <span className="text-[var(--color-text-secondary)]">
            Servings
          </span>

          <span className="font-medium tabular-nums text-[var(--color-text)]">
            {numberFormat.format(statistics.menuOccurrences)}
          </span>
        </div>

        <div className="flex items-center justify-between gap-3 text-xs">
          <span className="text-[var(--color-text-secondary)]">
            Feedback
          </span>

          <span className="font-medium tabular-nums text-[var(--color-text)]">
            {numberFormat.format(statistics.feedbackSubmissions)}
          </span>
        </div>
      </div>
    </div>
  );
}

export default function CombinationComparisonPanel({
  comparison,
  loading,
  analysisPeriodDays,
}: CombinationComparisonPanelProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading comparison...
        </p>
      </div>
    );
  }

  if (comparison.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-10 text-center">
        <p className="text-sm font-semibold text-[var(--color-text)]">
          No comparison available
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          No combination was served within the selected session.
        </p>
      </div>
    );
  }

  const periodLabel =
    analysisPeriodDays !== null
      ? `last ${analysisPeriodDays} completed days`
      : "the analysis period";

  return (
    <div className="space-y-2">
      {comparison.map((entry) => {
        const Icon = getTrendIcon(entry.trend);
        const hasEvidence = hasTrendEvidence(entry.trend);

        return (
          <details
            key={`${entry.combinationSignature}-${entry.mealSession}`}
            className="group overflow-hidden rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
          >
            <summary className="flex cursor-pointer list-none flex-wrap items-center justify-between gap-3 px-4 py-3 transition-colors hover:bg-[var(--color-surface-hover)]/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[var(--color-primary)]/30">
              <div className="min-w-0">
                <p className="break-words text-sm font-semibold text-[var(--color-text)]">
                  {formatComparisonCombinationName(entry)}
                </p>

                <p className="mt-0.5 text-xs text-[var(--color-text-secondary)]">
                  {formatMealSession(entry.mealSession)} session
                </p>
              </div>

              <span
                className={`inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2.5 py-1 text-xs font-semibold ${getTrendStyles(
                  entry.trend
                )}`}
              >
                <Icon size={14} aria-hidden="true" />
                {formatTrend(entry.trend)}
              </span>
            </summary>

            <div className="border-t border-[var(--color-border)] p-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <WindowSummary
                  title="Current period"
                  statistics={entry.currentPeriod}
                />

                <WindowSummary
                  title="Previous period"
                  statistics={entry.previousPeriod}
                />
              </div>

              {!hasEvidence && (
                <p className="mt-2 text-xs leading-5 text-[var(--color-text-secondary)]">
                  One of the two periods has no derived ratings, so no
                  trend is reported. A trend is never implied without
                  evidence in both periods.
                </p>
              )}
            </div>
          </details>
        );
      })}

      <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
        The current period covers {periodLabel}, and the previous
        period covers the equally long window immediately before it.
        The two windows never overlap. This comparison always uses the
        saved analysis period, not a one-time override.
      </p>
    </div>
  );
}
