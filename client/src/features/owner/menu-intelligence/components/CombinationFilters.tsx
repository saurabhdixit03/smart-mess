import {
  formatMealSessionFilter,
  HISTORY_MONTH_OPTIONS,
  MEAL_SESSION_FILTER_OPTIONS,
} from "../utils";

import type {
  HistoryMonths,
  MealSessionFilter,
} from "../types";

type CombinationFiltersProps = {
  mealSession: MealSessionFilter;
  months: HistoryMonths;
  onMealSessionChange: (mealSession: MealSessionFilter) => void;
  onMonthsChange: (months: HistoryMonths) => void;
  disabled?: boolean;
};

const selectClass =
  "h-10 min-w-0 rounded-lg border border-[var(--color-border)] " +
  "bg-[var(--color-surface)] px-3 text-sm text-[var(--color-text)] " +
  "focus-visible:outline-none focus-visible:ring-2 " +
  "focus-visible:ring-[var(--color-primary)] " +
  "disabled:cursor-not-allowed disabled:opacity-60";

/**
 * The shared filter of the menu combination intelligence section.
 *
 * The meal session filter applies to the statistics, the history and
 * the comparison. The history window is independent of the AI
 * analysis period.
 */
export default function CombinationFilters({
  mealSession,
  months,
  onMealSessionChange,
  onMonthsChange,
  disabled = false,
}: CombinationFiltersProps) {
  return (
    <div className="flex w-full flex-col gap-3 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:flex-row sm:items-center sm:justify-between sm:px-5">
      <div className="min-w-0">
        <h2 className="text-base font-semibold leading-6 text-[var(--color-text)]">
          Menu Combination Analytics
        </h2>

        <p className="mt-1 max-w-xl text-sm leading-5 text-[var(--color-text-secondary)]">
          How the two Sabji dishes performed together, and how that
          changed recently.
        </p>
      </div>

      <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row sm:items-end">
        <div className="flex w-full flex-col gap-1.5 sm:w-auto">
          <label
            htmlFor="combination-meal-session-filter"
            className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
          >
            Meal Session
          </label>

          <select
            id="combination-meal-session-filter"
            value={mealSession}
            disabled={disabled}
            onChange={(event) =>
              onMealSessionChange(
                event.target.value as MealSessionFilter
              )
            }
            className={`${selectClass} w-full sm:w-auto`}
          >
            {MEAL_SESSION_FILTER_OPTIONS.map((option) => (
              <option key={option} value={option}>
                {formatMealSessionFilter(option)}
              </option>
            ))}
          </select>
        </div>

        <div className="flex w-full flex-col gap-1.5 sm:w-auto">
          <label
            htmlFor="combination-history-months"
            className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
          >
            History Window
          </label>

          <select
            id="combination-history-months"
            value={months}
            disabled={disabled}
            onChange={(event) =>
              onMonthsChange(Number(event.target.value) as HistoryMonths)
            }
            className={`${selectClass} w-full sm:w-auto`}
          >
            {HISTORY_MONTH_OPTIONS.map((option) => (
              <option key={option} value={option}>
                Last {option} months
              </option>
            ))}
          </select>
        </div>
      </div>
    </div>
  );
}
