import { useMemo, useState } from "react";

import {
  ChartPie,
  Lightbulb,
  Sparkles,
  Utensils,
} from "lucide-react";

import {
  Button,
  Card,
  PageHeader,
} from "@/components/common/ui";

import AiSubjectSelector from "../components/AiSubjectSelector";
import CategoryStatusBanner from "../components/CategoryStatusBanner";
import CombinationSuggestionsList from "../components/CombinationSuggestionsList";
import DishAiInsightCard from "../components/DishAiInsightCard";
import MenuInsightsSubNavigation from "../components/MenuInsightsSubNavigation";
import OverallMenuSuggestions from "../components/OverallMenuSuggestions";
import { useCombinationIntelligence } from "../hooks/useCombinationIntelligence";
import { useMenuIntelligence } from "../hooks/useMenuIntelligence";
import {
  buildCombinationSelectorOptions,
  DEFAULT_HISTORY_MONTHS,
  formatMealSessionFilter,
  getSuggestionKey,
  hasAnalysisPeriodOverride,
  MEAL_SESSION_FILTER_OPTIONS,
  resolveEffectiveAnalysisPeriod,
  resolveManualAnalysisPeriodRequest,
} from "../utils";

import AnalysisPeriodOverride from "../components/AnalysisPeriodOverride";

import type {
  MealSessionFilter,
} from "../types";

/**
 * The AI intelligence categories of the menu insights.
 */
type AiCategory = "dish" | "overall" | "combination";

const aiCategories: {
  id: AiCategory;
  label: string;
  description: string;
  icon: typeof Lightbulb;
}[] = [
  {
    id: "dish",
    label: "Dish Intelligence",
    description:
      "The AI observation and the recommendation generated for each dish.",
    icon: Utensils,
  },
  {
    id: "overall",
    label: "Overall Meal Intelligence",
    description:
      "The AI recommendation generated from the overall meal feedback.",
    icon: Sparkles,
  },
  {
    id: "combination",
    label: "Combination Intelligence",
    description:
      "The AI recommendation generated for the Sabji combinations that had enough evidence.",
    icon: Lightbulb,
  },
];

export default function MenuInsightsAiPage() {
  const [activeCategory, setActiveCategory] =
    useState<AiCategory>("dish");

  const [mealSession, setMealSession] =
    useState<MealSessionFilter>("ALL");

  const [selectedDishId, setSelectedDishId] =
    useState<number | null>(null);

  const [selectedCombinationKey, setSelectedCombinationKey] =
    useState<string | null>(null);

  const [selectedOverallIndex, setSelectedOverallIndex] =
    useState<number | null>(null);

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
    loading: combinationLoading,
    error: combinationError,
    refresh: refreshCombinations,
  } = useCombinationIntelligence(mealSession, DEFAULT_HISTORY_MONTHS);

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

  /*
   * The selected combination and its options are derived the same
   * way, so the selector always shows the recommendation that is
   * read below it.
   */
  const combinationSelectorOptions = useMemo(
    () => buildCombinationSelectorOptions(suggestions),
    [suggestions]
  );

  const selectedCombination =
    suggestions.find(
      (suggestion) =>
        getSuggestionKey(suggestion) === selectedCombinationKey
    ) ??
    suggestions[0] ??
    null;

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
      await analyze(
        resolveManualAnalysisPeriodRequest(overridePeriodDays)
      );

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

  const activeCategoryDescription =
    aiCategories.find(
      (category) => category.id === activeCategory
    )?.description ?? "";

  return (
    <section className="space-y-4">
      <PageHeader
        title="AI Intelligence"
        description="AI-generated observations and recommendations from your customer feedback."
        action={
          <div className="flex w-full flex-wrap items-end justify-end gap-3 sm:w-auto">
            <AnalysisPeriodOverride
              savedAnalysisPeriodDays={savedAnalysisPeriodDays}
              overridePeriodDays={overridePeriodDays}
              onOverrideChange={setOverridePeriodDays}
              disabled={analyzing || loading}
            />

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
          </div>
        }
      />

      <MenuInsightsSubNavigation />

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
            Loading AI intelligence...
          </p>
        </div>
      ) : error ? (
        <Card>
          <Card.Body className="py-10 text-center">
            <div role="alert">
              <h2 className="text-lg font-semibold text-[var(--color-text)]">
                Unable to load AI intelligence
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
        <div className="space-y-4">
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

          <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]">
            <div
              role="tablist"
              aria-label="AI intelligence categories"
              className="flex flex-wrap gap-1 border-b border-[var(--color-border)] p-1.5"
            >
              {aiCategories.map((category) => {
                const isActive = category.id === activeCategory;
                const Icon = category.icon;

                return (
                  <button
                    key={category.id}
                    type="button"
                    role="tab"
                    id={`ai-tab-${category.id}`}
                    aria-selected={isActive}
                    aria-controls={`ai-panel-${category.id}`}
                    tabIndex={isActive ? 0 : -1}
                    onClick={() =>
                      setActiveCategory(category.id)
                    }
                    className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--color-primary)]/30 ${
                      isActive
                        ? "bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
                        : "text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)]/60 hover:text-[var(--color-text)]"
                    }`}
                  >
                    <Icon size={15} aria-hidden="true" />

                    {category.label}
                  </button>
                );
              })}
            </div>

            <div className="p-4">
              <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
                {activeCategoryDescription}
              </p>

              <div
                role="tabpanel"
                id={`ai-panel-${activeCategory}`}
                aria-labelledby={`ai-tab-${activeCategory}`}
                className="mt-4"
              >
                {activeCategory === "dish" &&
                  (selectedDish ? (
                    <div className="space-y-4">
                      <AiSubjectSelector
                        id="ai-dish-selector"
                        label="Select Dish"
                        value={String(selectedDish.dishId)}
                        options={suggestedDishes.map((dish) => ({
                          value: String(dish.dishId),
                          label: `${dish.dishName}${
                            dish.active ? "" : " (Inactive)"
                          }`,
                        }))}
                        onChange={(value) =>
                          setSelectedDishId(Number(value))
                        }
                        hint={
                          <>
                            {suggestedDishes.length} dish
                            {suggestedDishes.length === 1
                              ? ""
                              : "es"}{" "}
                            with AI suggestions
                          </>
                        }
                      />

                      <DishAiInsightCard dish={selectedDish} />
                    </div>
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
                          Generate AI insights to see dish observations
                          and recommendations based on customer
                          feedback.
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
                  ))}

                {activeCategory === "overall" && (
                  <OverallMenuSuggestions
                    overview={overview}
                    selectedIndex={selectedOverallIndex}
                    onSelectedIndexChange={setSelectedOverallIndex}
                  />
                )}

                {activeCategory === "combination" &&
                  (combinationError ? (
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
                          onClick={() =>
                            void refreshCombinations()
                          }
                        >
                          Try again
                        </Button>
                      </Card.Body>
                    </Card>
                  ) : (
                    <div className="space-y-4">
                      {/*
                        The combination and the meal session sit in
                        one row, so the owner changes both scopes of
                        the recommendation in one place.
                      */}
                      <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
                        <AiSubjectSelector
                          id="ai-combination-selector"
                          label="Select Combination"
                          value={
                            selectedCombination
                              ? getSuggestionKey(
                                  selectedCombination
                                )
                              : ""
                          }
                          options={combinationSelectorOptions}
                          onChange={setSelectedCombinationKey}
                          disabled={combinationLoading}
                          widthClassName="md:w-auto"
                          hint={
                            <>
                              {suggestions.length} combination
                              {suggestions.length === 1
                                ? ""
                                : "s"}{" "}
                              with an AI recommendation
                            </>
                          }
                        />

                        <div className="flex w-full flex-col gap-1.5 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 md:w-auto">
                          <label
                            htmlFor="ai-combination-session-filter"
                            className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
                          >
                            Meal Session
                          </label>

                          <select
                            id="ai-combination-session-filter"
                            value={mealSession}
                            disabled={combinationLoading}
                            onChange={(event) =>
                              setMealSession(
                                event.target
                                  .value as MealSessionFilter
                              )
                            }
                            className="h-11 w-full rounded-lg border border-[var(--color-border)] bg-[var(--color-surface)] px-3 text-sm font-medium text-[var(--color-text)] outline-none transition-colors focus:border-[var(--color-primary)] focus:ring-2 focus:ring-[var(--color-primary)]/20 disabled:cursor-not-allowed disabled:opacity-60 md:w-auto"
                          >
                            {MEAL_SESSION_FILTER_OPTIONS.map(
                              (option) => (
                                <option
                                  key={option}
                                  value={option}
                                >
                                  {formatMealSessionFilter(
                                    option
                                  )}
                                </option>
                              )
                            )}
                          </select>

                          <p className="text-xs text-[var(--color-text-secondary)]">
                            The recommendations of one meal session.
                          </p>
                        </div>
                      </div>

                      <CombinationSuggestionsList
                        suggestions={suggestions}
                        loading={combinationLoading}
                        selectedSignature={selectedCombinationKey}
                      />
                    </div>
                  ))}
              </div>
            </div>
          </div>

          <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
            AI recommendations are decision-support suggestions. Final
            menu decisions remain with the owner.
          </p>
        </div>
      )}
    </section>
  );
}
