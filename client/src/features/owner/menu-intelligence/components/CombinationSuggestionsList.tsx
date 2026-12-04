import {
  ArrowUpRight,
  Lightbulb,
  Users,
  Utensils,
} from "lucide-react";

import {
  formatMealSession,
  formatSuggestionCombinationName,
} from "../utils";

import type {
  MenuCombinationSuggestion,
  SuggestionPriority,
} from "../types";

type CombinationSuggestionsListProps = {
  suggestions: MenuCombinationSuggestion[];
  loading: boolean;
};

function getPriorityStyles(priority: SuggestionPriority): string {
  switch (priority) {
    case "HIGH":
      return "border-red-200 bg-red-50 text-red-700";

    case "MEDIUM":
      return "border-amber-200 bg-amber-50 text-amber-700";

    case "LOW":
      return "border-green-200 bg-green-50 text-green-700";
  }
}

/**
 * The original Sabji slot roles of a suggestion.
 *
 * The primary pair is exposed in canonical sorted order, which is not
 * the original slot order. The original roles are shown separately,
 * and are omitted when the snapshot did not contain them.
 */
function formatOriginalSlots(
  suggestion: MenuCombinationSuggestion
): string | null {
  const original = suggestion.originalSlots;

  if (!original) {
    return null;
  }

  const sabjiOne = original.sabjiOne?.dishName?.trim();
  const sabjiTwo = original.sabjiTwo?.dishName?.trim();

  if (!sabjiOne || !sabjiTwo) {
    return null;
  }

  return `Originally served as ${sabjiOne} + ${sabjiTwo}`;
}

export default function CombinationSuggestionsList({
  suggestions,
  loading,
}: CombinationSuggestionsListProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination suggestions...
        </p>
      </div>
    );
  }

  if (suggestions.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-10 text-center">
        <Lightbulb
          size={26}
          className="mx-auto mb-3 text-[var(--color-text-secondary)]"
          aria-hidden="true"
        />

        <p className="text-sm font-semibold text-[var(--color-text)]">
          No combination suggestions
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          The latest analysis did not produce any recommendation for
          this selection. A combination without sufficient evidence is
          never given a suggestion.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-3">
      {suggestions.map((suggestion) => {
        const originalSlots = formatOriginalSlots(suggestion);

        return (
          <article
            key={`${suggestion.combinationSignature}-${suggestion.mealSession}`}
            className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4"
          >
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="flex min-w-0 items-start gap-3">
                <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
                  <Utensils size={18} aria-hidden="true" />
                </div>

                <div className="min-w-0">
                  <h3 className="break-words text-sm font-semibold text-[var(--color-text)]">
                    {formatSuggestionCombinationName(suggestion)}
                  </h3>

                  <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                    {formatMealSession(suggestion.mealSession)} session
                    {" · "}
                    {suggestion.periodStart} to{" "}
                    {suggestion.periodEnd}
                  </p>

                  {originalSlots && (
                    <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                      {originalSlots}
                    </p>
                  )}
                </div>
              </div>

              <span
                className={`shrink-0 rounded-full border px-2.5 py-1 text-xs font-semibold ${getPriorityStyles(
                  suggestion.priority
                )}`}
              >
                {suggestion.priority} Priority
              </span>
            </div>

            <div className="mt-3">
              <p className="text-xs font-medium text-[var(--color-text-secondary)]">
                Observation
              </p>

              <p className="mt-1 text-sm leading-6 text-[var(--color-text)]">
                {suggestion.observation}
              </p>
            </div>

            <div className="mt-3 rounded-lg border border-[var(--color-primary)]/20 bg-[var(--color-primary)]/[0.04] p-3">
              <div className="flex items-center gap-2">
                <ArrowUpRight
                  size={17}
                  className="text-[var(--color-primary)]"
                  aria-hidden="true"
                />

                <p className="text-xs font-semibold text-[var(--color-primary)]">
                  Recommendation
                </p>
              </div>

              <p className="mt-2 text-sm leading-6 text-[var(--color-text)]">
                {suggestion.recommendation}
              </p>
            </div>
          </article>
        );
      })}

      <p className="flex items-center gap-2 text-xs leading-5 text-[var(--color-text-secondary)]">
        <Users size={14} aria-hidden="true" />
        These are AI-generated decision-support suggestions. Final menu
        decisions remain with the owner.
      </p>
    </div>
  );
}
