import {
  BarChart3,
  ChevronDown,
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

type CombinationDetailCardsProps = {
  statistics: MenuCombinationStatistics[];
  loading: boolean;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The supporting comments of one combination.
 *
 * An overall meal comment and a comment about one of the two primary
 * Sabji dishes are reported separately, so the attribution of every
 * comment is preserved.
 */
function CommentList({
  title,
  comments,
}: {
  title: string;
  comments: MenuCombinationStatistics["overallComments"];
}) {
  if (comments.length === 0) {
    return null;
  }

  return (
    <div>
      <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
        {title}
      </p>

      <ul className="mt-1 space-y-1">
        {comments.map((comment) => (
          <li
            key={comment.text}
            className="text-xs leading-5 text-[var(--color-text)]"
          >
            &ldquo;{comment.text}&rdquo;
            {comment.occurrences > 1 && (
              <span className="ml-1 text-[var(--color-text-secondary)]">
                ({numberFormat.format(comment.occurrences)} times)
              </span>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

/**
 * The full evidence of one combination.
 *
 * Every combination is collapsed by default, so the detail view shows
 * a scannable list instead of a wall of figures. The evidence stays
 * fully available by expanding the combination.
 */
export default function CombinationDetailCards({
  statistics,
  loading,
}: CombinationDetailCardsProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination details...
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
          No combination details
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          No combination was served within the selected window and
          session.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-2">
      {statistics.map((entry) => (
        <details
          key={`${entry.combinationSignature}-${entry.mealSession}`}
          className="group overflow-hidden rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        >
          <summary className="flex cursor-pointer list-none flex-wrap items-center justify-between gap-3 px-4 py-3 transition-colors hover:bg-[var(--color-surface-hover)]/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[var(--color-primary)]/30">
            <div className="flex min-w-0 items-center gap-3">
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
                <Utensils size={17} aria-hidden="true" />
              </span>

              <div className="min-w-0">
                <p className="break-words text-sm font-semibold text-[var(--color-text)]">
                  {formatStatisticsCombinationName(entry)}
                </p>

                <p className="mt-0.5 text-xs text-[var(--color-text-secondary)]">
                  {formatMealSession(entry.mealSession)} session ·{" "}
                  {numberFormat.format(entry.menuOccurrences)} servings ·{" "}
                  {numberFormat.format(entry.feedbackSubmissions)} feedback
                </p>
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-2">
              <ClassificationBadge
                classification={entry.performanceClassification}
              />

              <ChevronDown
                size={16}
                aria-hidden="true"
                className="text-[var(--color-text-secondary)] transition-transform duration-200 group-open:rotate-180"
              />
            </div>
          </summary>

          <div className="border-t border-[var(--color-border)] p-4">
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
                <p className="flex items-center gap-1.5 text-xs text-[var(--color-text-secondary)]">
                  <Star size={13} aria-hidden="true" />
                  Derived rating
                </p>

                <p className="mt-1 text-lg font-bold tabular-nums text-[var(--color-text)]">
                  {formatDerivedRating(entry.derivedAverageRating)}
                </p>

                <p className="text-[11px] leading-4 text-[var(--color-text-secondary)]">
                  from {numberFormat.format(entry.derivedRatingCount)}{" "}
                  derived ratings
                </p>
              </div>

              <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
                <p className="flex items-center gap-1.5 text-xs text-[var(--color-text-secondary)]">
                  <Utensils size={13} aria-hidden="true" />
                  Servings
                </p>

                <p className="mt-1 text-lg font-bold tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.menuOccurrences)}
                </p>

                <p className="text-[11px] leading-4 text-[var(--color-text-secondary)]">
                  distinct menus served
                </p>
              </div>

              <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
                <p className="flex items-center gap-1.5 text-xs text-[var(--color-text-secondary)]">
                  <MessageSquareText size={13} aria-hidden="true" />
                  Feedback
                </p>

                <p className="mt-1 text-lg font-bold tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.feedbackSubmissions)}
                </p>

                <p className="text-[11px] leading-4 text-[var(--color-text-secondary)]">
                  distinct submissions
                </p>
              </div>

              <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-3">
                <p className="flex items-center gap-1.5 text-xs text-[var(--color-text-secondary)]">
                  <Users size={13} aria-hidden="true" />
                  Customers
                </p>

                <p className="mt-1 text-lg font-bold tabular-nums text-[var(--color-text)]">
                  {numberFormat.format(entry.distinctCustomers)}
                </p>

                <p className="text-[11px] leading-4 text-[var(--color-text-secondary)]">
                  distinct customers
                </p>
              </div>
            </div>

            <div className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-2">
              <div className="rounded-lg border border-[var(--color-border)] p-3">
                <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
                  Derived rating distribution
                </p>

                <div className="mt-2 space-y-1">
                  {[
                    { label: "1 star", count: entry.oneStarCount },
                    { label: "2 stars", count: entry.twoStarCount },
                    { label: "3 stars", count: entry.threeStarCount },
                    { label: "4 stars", count: entry.fourStarCount },
                    { label: "5 stars", count: entry.fiveStarCount },
                  ].map((bucket) => (
                    <div
                      key={bucket.label}
                      className="flex items-center justify-between gap-3 text-xs"
                    >
                      <span className="text-[var(--color-text-secondary)]">
                        {bucket.label}
                      </span>

                      <span className="font-medium tabular-nums text-[var(--color-text)]">
                        {numberFormat.format(bucket.count)}
                      </span>
                    </div>
                  ))}
                </div>

                <p className="mt-2 text-[11px] leading-4 text-[var(--color-text-secondary)]">
                  Consistency: {formatConsistency(entry.consistencyScore)}
                </p>
              </div>

              <div className="space-y-3 rounded-lg border border-[var(--color-border)] p-3">
                {entry.supportingDishVariations.length > 0 && (
                  <div>
                    <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
                      Supporting dishes
                    </p>

                    <ul className="mt-1 space-y-1">
                      {entry.supportingDishVariations.map(
                        (variation) => (
                          <li
                            key={`${variation.slot}-${variation.dishId ?? variation.dishName}`}
                            className="flex items-center justify-between gap-3 text-xs"
                          >
                            <span className="min-w-0 truncate text-[var(--color-text)]">
                              {variation.dishName ?? "Unknown dish"}
                              <span className="ml-1 text-[var(--color-text-secondary)]">
                                ({variation.slot})
                              </span>
                            </span>

                            <span className="shrink-0 font-medium tabular-nums text-[var(--color-text)]">
                              {numberFormat.format(
                                variation.menuOccurrences
                              )}
                            </span>
                          </li>
                        )
                      )}
                    </ul>
                  </div>
                )}

                {entry.mealOptionBreakdown.length > 0 && (
                  <div>
                    <p className="text-xs font-semibold text-[var(--color-text-secondary)]">
                      Meal options (supporting context)
                    </p>

                    <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1">
                      {entry.mealOptionBreakdown.map((option) => (
                        <span
                          key={option.mealOption}
                          className="text-xs text-[var(--color-text)]"
                        >
                          {option.mealOption === "HALF"
                            ? "Half"
                            : "Full"}
                          :{" "}
                          <span className="font-medium tabular-nums">
                            {numberFormat.format(
                              option.feedbackSubmissions
                            )}
                          </span>
                        </span>
                      ))}
                    </div>

                    {entry.mealOptionAverageDifference !== null && (
                      <p className="mt-1 text-[11px] leading-4 text-[var(--color-text-secondary)]">
                        Rating difference between half and full:{" "}
                        {formatDerivedRating(
                          entry.mealOptionAverageDifference
                        )}
                      </p>
                    )}
                  </div>
                )}

                <CommentList
                  title="Overall meal comments"
                  comments={entry.overallComments}
                />

                <CommentList
                  title="Pair dish comments"
                  comments={entry.pairDishComments}
                />

                {entry.overallComments.length === 0 &&
                  entry.pairDishComments.length === 0 && (
                    <p className="text-xs text-[var(--color-text-secondary)]">
                      No supporting comments recorded.
                    </p>
                  )}
              </div>
            </div>
          </div>
        </details>
      ))}

      <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
        Expand a combination to see its rating distribution, the
        supporting dishes, the meal options and the recorded comments.
      </p>
    </div>
  );
}
