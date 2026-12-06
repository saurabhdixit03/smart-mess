import {
  ArrowUpRight,
  Lightbulb,
  Users,
  Utensils,
} from "lucide-react";

import {
  formatMealSession,
  formatSuggestionCombinationName,
  getSuggestionKey,
} from "../utils";

import type {
  MenuCombinationSuggestion,
  SuggestionPriority,
} from "../types";

type CombinationSuggestionsListProps = {
  suggestions: MenuCombinationSuggestion[];
  loading: boolean;

  /**
   * The identifier of the selected combination. It is null when no
   * combination is selected, which shows the first one.
   */
  selectedSignature: string | null;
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

/**
 * The AI recommendation of the selected combination.
 *
 * The owner selects the combination to read, in the same way the
 * dish is selected for the dish intelligence. The session is part of
 * the selection, because the same pair is a separate subject in the
 * lunch and in the dinner session.
 */
export default function CombinationSuggestionsList({
  suggestions,
  loading,
  selectedSignature,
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

  /*
   * The selected combination is derived from the owner's choice and
   * the available suggestions. A choice that no longer exists falls
   * back to the first suggestion, so the state never has to be
   * corrected from an effect.
   */
  const selected =
    suggestions.find(
      (suggestion) =>
        getSuggestionKey(suggestion) === selectedSignature
    ) ?? suggestions[0];

  const originalSlots = formatOriginalSlots(selected);

  return (
    <div className="space-y-4">
      <article className="rounded-xl border border-[var(--color-primary)]/20 bg-[var(--color-primary)]/[0.03] p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="flex min-w-0 items-start gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
              <Utensils size={18} aria-hidden="true" />
            </div>

            <div className="min-w-0">
              {/*
                The two dish names are the heading of the card, so
                the combination a recommendation belongs to is
                always visible without reading the observation.
              */}
              <h3 className="break-words text-base font-semibold tracking-tight text-[var(--color-text)]">
                {formatSuggestionCombinationName(selected)}
              </h3>

              <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                AI Combination Recommendation
              </p>

              <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                {formatMealSession(selected.mealSession)} session
                {" · "}
                {selected.periodStart} to {selected.periodEnd}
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
              selected.priority
            )}`}
          >
            {selected.priority} Priority
          </span>
        </div>

        <div className="mt-3">
          <p className="text-xs font-medium text-[var(--color-text-secondary)]">
            Observation
          </p>

          <p className="mt-1 text-sm leading-6 text-[var(--color-text)]">
            {selected.observation}
          </p>
        </div>

        <div className="mt-3 rounded-lg border border-[var(--color-primary)]/20 bg-[var(--color-surface)] p-3">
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
            {selected.recommendation}
          </p>
        </div>
      </article>

      <p className="flex items-center gap-2 text-xs leading-5 text-[var(--color-text-secondary)]">
        <Users size={14} aria-hidden="true" />
        These are AI-generated decision-support suggestions. Final menu
        decisions remain with the owner.
      </p>
    </div>
  );
}
