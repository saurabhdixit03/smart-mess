import { useMemo, useState } from "react";

import {
  ChartPie,
  LayoutGrid,
  Sparkles,
} from "lucide-react";

import {
  Button,
  Card,
  PageHeader,
} from "@/components/common/ui";

import AnalysisPeriodOverride from "../components/AnalysisPeriodOverride";
import CategoryStatusBanner from "../components/CategoryStatusBanner";
import CombinationComparisonPanel from "../components/CombinationComparisonPanel";
import CombinationFilters from "../components/CombinationFilters";
import CombinationHistoryChart from "../components/CombinationHistoryChart";
import CombinationStatisticsTable from "../components/CombinationStatisticsTable";
import CombinationSuggestionsList from "../components/CombinationSuggestionsList";
import DishIntelligenceCard from "../components/DishIntelligenceCard";
import DishIntelligenceCharts from "../components/DishIntelligenceCharts";
import OverallMenuSuggestions from "../components/OverallMenuSuggestions";
import { useCombinationIntelligence } from "../hooks/useCombinationIntelligence";
import { useMenuIntelligence } from "../hooks/useMenuIntelligence";
import {
  DEFAULT_HISTORY_MONTHS,
  hasAnalysisPeriodOverride,
  resolveEffectiveAnalysisPeriod,
  resolveManualAnalysisPeriodRequest,
} from "../utils";

import type {
  HistoryMonths,
  MealSessionFilter,
} from "../types";

type IntelligenceView = "cards" | "charts";

export default function MenuIntelligencePage() {
  const [view, setView] = useState<IntelligenceView>("cards");

  const [selectedDishId, setSelectedDishId] =
    useState<number | null>(null);

  const [mealSession, setMealSession] =
    useState<MealSessionFilter>("ALL");

  const [months, setMonths] =
    useState<HistoryMonths>(DEFAULT_HISTORY_MONTHS);

  /*
   * The one-time analysis period override. It is never saved as the
   * owner preference, so the saved preference is unchanged by it.
   */
  const [overridePeriodDays, setOverridePeriodDays] =
    useState<number | null>(null);

  const {
    dishes,
    overview,
    categoryStatuses,
    savedAnalysisPeriodDays,
    loading,
    error,
    analyzing,
    analyze,
    refresh,
  } = useMenuIntelligence();

  const {
    suggestions,
    statistics,
    history,
    comparison,
    loading: combinationLoading,
    error: combinationError,
    refresh: refreshCombinations,
  } = useCombinationIntelligence(mealSession, months);

  const suggestedDishes = useMemo(
    () =>
      dishes.filter(
        (dish) => dish.aiSuggestion !== null
      ),
    [dishes]
  );

  /*
   * The selected dish is derived from the owner's choice and the
   * available suggestions. A choice that no longer exists falls back
   * to the first suggestion, so the state never has to be corrected
   * from an effect.
   */
  const selectedDish =
    suggestedDishes.find(
      (dish) => dish.dishId === selectedDishId
    ) ??
    suggestedDishes[0] ??
    null;

  const hasSuggestedDishes = suggestedDishes.length > 0;

  /*
   * The analysis period that a manual run actually used. An active
   * override wins over the saved preference.
   */
  const effectiveAnalysisPeriodDays =
    resolveEffectiveAnalysisPeriod(
      savedAnalysisPeriodDays,
      overridePeriodDays
    );

  const overrideActive = hasAnalysisPeriodOverride(
    overridePeriodDays
  );

  const handleAnalyze = async () => {
    try {
      /*
       * Without an override the saved preference is used, so no
       * period is sent and the backend resolves it.
       */
      await analyze(
        resolveManualAnalysisPeriodRequest(overridePeriodDays)
      );

      /*
       * A new analysis can change the combination suggestions, the
       * statistics and the comparison, so they are reloaded as well.
       */
      await refreshCombinations();
    } catch {
      // The hook already stores the API error in its state.
    }
  };

  const handleRefresh = async () => {
    await Promise.all([
      refresh(),
      refreshCombinations(),
    ]);
  };

  const handleRefreshCombinations = async () => {
    await refreshCombinations();
  };

  return (
    <section className="space-y-4">
      <PageHeader
        title="Menu Intelligence"
        description="Explore customer ratings, dish performance, and AI-powered recommendations."
        action={
          <div className="flex w-full flex-wrap items-end justify-end gap-3 sm:w-auto">
            <AnalysisPeriodOverride
              savedAnalysisPeriodDays={savedAnalysisPeriodDays}
              overridePeriodDays={overridePeriodDays}
              onOverrideChange={setOverridePeriodDays}
              disabled={analyzing || loading}
            />

            <div className="flex w-full flex-wrap items-center justify-end gap-2 sm:w-auto">
              <Button
                type="button"
                variant="primary"
                className="shrink-0"
                disabled={analyzing || loading}
                onClick={() => void handleAnalyze()}
              >
                <Sparkles size={16} aria-hidden="true" />
                {analyzing ? "Analyzing..." : "Generate AI Insights"}
              </Button>

              {hasSuggestedDishes && (
                <Button
                  type="button"
                  variant="outline"
                  className="shrink-0"
                  title={
                    view === "cards"
                      ? "Switch to chart view"
                      : "Switch to card view"
                  }
                  onClick={() =>
                    setView((previous) =>
                      previous === "cards" ? "charts" : "cards"
                    )
                  }
                >
                  {view === "cards" ? (
                    <ChartPie size={16} aria-hidden="true" />
                  ) : (
                    <LayoutGrid size={16} aria-hidden="true" />
                  )}

                  {view === "cards" ? "Chart View" : "Card View"}
                </Button>
              )}
            </div>
          </div>
        }
      />

      {analyzing && (
        <p
          className="text-sm text-[var(--color-text-secondary)]"
          role="status"
        >
          AI is analyzing your menu and customer feedback. Please wait...
        </p>
      )}

      {loading ? (
        <div
          className="flex min-h-64 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
          role="status"
        >
          <p className="text-sm text-[var(--color-text-secondary)]">
            Loading menu intelligence...
          </p>
        </div>
      ) : error ? (
        <Card>
          <Card.Body className="py-10 text-center">
            <div role="alert">
              <h2 className="text-lg font-semibold text-[var(--color-text)]">
                Unable to load menu intelligence
              </h2>

              <p className="mx-auto mt-2 max-w-md text-sm text-[var(--color-text-secondary)]">
                {error}
              </p>
            </div>

            <Button
              type="button"
              variant="secondary"
              className="mt-5"
              onClick={() => void handleRefresh()}
            >
              Try again
            </Button>
          </Card.Body>
        </Card>
      ) : (
        <div className="space-y-5">
          <CategoryStatusBanner categoryStatuses={categoryStatuses} />

          <section className="flex flex-col gap-3 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:flex-row sm:items-center sm:justify-between sm:px-5">
            <div className="min-w-0">
              <p className="text-sm font-semibold text-[var(--color-text)]">
                AI analysis period
              </p>

              <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                {overrideActive
                  ? `The next manual analysis uses the last ${effectiveAnalysisPeriodDays} completed days of feedback. This is a one-time override, so the saved preference is unchanged.`
                  : savedAnalysisPeriodDays !== null
                    ? `The scheduled and manual analysis use the last ${savedAnalysisPeriodDays} completed days of feedback.`
                    : "The saved analysis period could not be loaded. The analysis uses the default of 7 days."}
              </p>
            </div>

            <span
              className={`shrink-0 rounded-full border px-2.5 py-1 text-xs font-medium ${
                overrideActive
                  ? "border-amber-300 bg-amber-50 text-amber-800"
                  : "border-[var(--color-border)] bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]"
              }`}
            >
              {overrideActive
                ? `${effectiveAnalysisPeriodDays} days (one-time)`
                : savedAnalysisPeriodDays !== null
                  ? `${savedAnalysisPeriodDays} days`
                  : "7 days (default)"}
            </span>
          </section>

          <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
            <section className="min-w-0 space-y-4">
              <div className="flex flex-col gap-4 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:flex-row sm:items-center sm:justify-between sm:px-5">
                <div className="min-w-0">
                  <h2 className="text-base font-semibold leading-6 text-[var(--color-text)]">
                    Dish Intelligence
                  </h2>

                  <p className="mt-1 max-w-xl text-sm leading-5 text-[var(--color-text-secondary)]">
                    Explore AI-generated observations and recommendations for each dish.
                  </p>
                </div>

                {hasSuggestedDishes && (
                  <div className="flex w-full flex-col gap-1.5 sm:w-[35rem] sm:shrink-0">
                    <label
                      htmlFor="dish-intelligence-selector"
                      className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
                    >
                      Select Dish
                    </label>

                    <select
                      id="dish-intelligence-selector"
                      value={selectedDish?.dishId ?? ""}
                      onChange={(event) =>
                        setSelectedDishId(Number(event.target.value))
                      }
                      className="h-11 w-full rounded-lg border border-[var(--color-border)] bg-[var(--color-surface)] px-3 text-sm font-medium text-[var(--color-text)] outline-none transition-colors focus:border-[var(--color-primary)] focus:ring-2 focus:ring-[var(--color-primary)]/20"
                    >
                      {suggestedDishes.map((dish) => (
                        <option
                          key={dish.dishId}
                          value={dish.dishId}
                        >
                          {dish.dishName}
                          {dish.active ? "" : " (Inactive)"}
                        </option>
                      ))}
                    </select>

                    <p className="text-xs text-[var(--color-text-secondary)]">
                      {suggestedDishes.length} dish
                      {suggestedDishes.length === 1 ? "" : "es"} with AI suggestions
                    </p>
                  </div>
                )}
              </div>

              {hasSuggestedDishes ? (
                view === "cards" ? (
                  <DishIntelligenceCard dish={selectedDish} />
                ) : (
                  <DishIntelligenceCharts dish={selectedDish} />
                )
              ) : (
                <Card>
                  <Card.Body className="py-10 text-center">
                    <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-surface-hover)]">
                      <ChartPie
                        size={22}
                        className="text-[var(--color-text-secondary)]"
                        aria-hidden="true"
                      />
                    </div>

                    <h3 className="mt-4 text-lg font-semibold text-[var(--color-text)]">
                      No AI suggestions available
                    </h3>

                    <p className="mx-auto mt-2 max-w-md text-sm text-[var(--color-text-secondary)]">
                      Generate AI insights to see dish observations and recommendations
                      based on customer feedback.
                    </p>

                    <Button
                      type="button"
                      variant="secondary"
                      className="mt-5"
                      onClick={() => void handleRefresh()}
                    >
                      Refresh
                    </Button>
                  </Card.Body>
                </Card>
              )}
            </section>

            <OverallMenuSuggestions overview={overview} />
          </div>

          <CombinationFilters
            mealSession={mealSession}
            months={months}
            onMealSessionChange={setMealSession}
            onMonthsChange={setMonths}
            disabled={combinationLoading}
          />

          {combinationError ? (
            <Card>
              <Card.Body className="py-10 text-center">
                <div role="alert">
                  <h2 className="text-lg font-semibold text-[var(--color-text)]">
                    Unable to load combination intelligence
                  </h2>

                  <p className="mx-auto mt-2 max-w-md text-sm text-[var(--color-text-secondary)]">
                    {combinationError}
                  </p>
                </div>

                <Button
                  type="button"
                  variant="secondary"
                  className="mt-5"
                  onClick={() => void handleRefreshCombinations()}
                >
                  Try again
                </Button>
              </Card.Body>
            </Card>
          ) : (
            <div className="space-y-5">
              <section className="space-y-3">
                <div>
                  <h2 className="text-base font-semibold tracking-tight text-[var(--color-text)]">
                    Combination Suggestions
                  </h2>

                  <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
                    AI recommendations for the combinations that had
                    enough evidence.
                  </p>
                </div>

                <CombinationSuggestionsList
                  suggestions={suggestions}
                  loading={combinationLoading}
                />
              </section>

              <section className="space-y-3">
                <div>
                  <h2 className="text-base font-semibold tracking-tight text-[var(--color-text)]">
                    Combination Statistics
                  </h2>

                  <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
                    Servings, feedback, customers and derived ratings
                    for each combination.
                  </p>
                </div>

                <CombinationStatisticsTable
                  statistics={statistics}
                  loading={combinationLoading}
                />
              </section>

              <section className="space-y-3">
                <div>
                  <h2 className="text-base font-semibold tracking-tight text-[var(--color-text)]">
                    Historical Performance
                  </h2>

                  <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
                    Monthly performance over the selected history window.
                  </p>
                </div>

                <CombinationHistoryChart
                  history={history}
                  loading={combinationLoading}
                />
              </section>

              <section className="space-y-3">
                <div>
                  <h2 className="text-base font-semibold tracking-tight text-[var(--color-text)]">
                    Current vs Previous Period
                  </h2>

                  <p className="mt-1 text-sm text-[var(--color-text-secondary)]">
                    The current analysis period against the equally long
                    window before it.
                  </p>
                </div>

                <CombinationComparisonPanel
                  comparison={comparison}
                  loading={combinationLoading}
                  analysisPeriodDays={savedAnalysisPeriodDays}
                />
              </section>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
