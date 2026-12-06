import { useMemo, useState } from "react";

import {
  ChartPie,
  Star,
  TrendingUp,
} from "lucide-react";

import {
  Button,
  Card,
  PageHeader,
} from "@/components/common/ui";

import AnalyticsSectionHeader from "../components/AnalyticsSectionHeader";
import AnalyticsViewToggle, {
  type AnalyticsView,
} from "../components/AnalyticsViewToggle";
import CategoryStatusBanner from "../components/CategoryStatusBanner";
import CombinationAnalyticsPanel from "../components/CombinationAnalyticsPanel";
import CombinationFilters from "../components/CombinationFilters";
import DishAnalyticsCard from "../components/DishAnalyticsCard";
import DishIntelligenceCharts from "../components/DishIntelligenceCharts";
import MenuInsightsSubNavigation from "../components/MenuInsightsSubNavigation";
import SummaryStatCard from "../components/SummaryStatCard";
import { useCombinationIntelligence } from "../hooks/useCombinationIntelligence";
import { useMenuIntelligence } from "../hooks/useMenuIntelligence";
import {
  DEFAULT_HISTORY_MONTHS,
  formatDerivedRating,
} from "../utils";

import type {
  HistoryMonths,
  MealSessionFilter,
} from "../types";

type DishView = AnalyticsView;

const numberFormat = new Intl.NumberFormat("en-IN");

export default function MenuInsightsStatisticsPage() {
  const [dishView, setDishView] = useState<DishView>("cards");

  const [selectedDishId, setSelectedDishId] =
    useState<number | null>(null);

  const [mealSession, setMealSession] =
    useState<MealSessionFilter>("ALL");

  const [months, setMonths] =
    useState<HistoryMonths>(DEFAULT_HISTORY_MONTHS);

  const {
    dishes,
    categoryStatuses,
    savedAnalysisPeriodDays,
    loading,
    error,
    refresh,
  } = useMenuIntelligence();

  const {
    statistics,
    history,
    comparison,
    loading: combinationLoading,
    error: combinationError,
    refresh: refreshCombinations,
  } = useCombinationIntelligence(mealSession, months);

  /*
   * The dish statistics are shown for every dish, because the
   * recorded figures exist even when the AI never analysed the dish.
   */
  const selectedDish =
    dishes.find((dish) => dish.dishId === selectedDishId) ??
    dishes[0] ??
    null;

  const dishSummary = useMemo(() => {
    let totalRatings = 0;
    let totalComments = 0;
    let ratingTotal = 0;

    for (const dish of dishes) {
      totalRatings += dish.totalRatings;
      totalComments += dish.totalComments;

      if (
        dish.averageRating !== null &&
        dish.totalRatings > 0
      ) {
        ratingTotal +=
          dish.averageRating * dish.totalRatings;
      }
    }

    return {
      dishCount: dishes.length,
      totalRatings,
      totalComments,
      averageRating:
        totalRatings > 0 ? ratingTotal / totalRatings : null,
    };
  }, [dishes]);

  const handleRefresh = async () => {
    await Promise.all([
      refresh(),
      refreshCombinations(),
    ]);
  };

  return (
    <section className="space-y-4">
      <PageHeader
        title="Statistics & Analytics"
        description="Recorded menu performance, feedback and historical trends from your customer data."
        action={
          <Button
            type="button"
            variant="secondary"
            className="shrink-0"
            onClick={() => void handleRefresh()}
          >
            Refresh
          </Button>
        }
      />

      <MenuInsightsSubNavigation />

      {loading ? (
        <div
          className="flex min-h-64 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
          role="status"
        >
          <p className="text-sm text-[var(--color-text-secondary)]">
            Loading menu statistics...
          </p>
        </div>
      ) : error ? (
        <Card>
          <Card.Body className="py-10 text-center">
            <div role="alert">
              <h2 className="text-lg font-semibold text-[var(--color-text)]">
                Unable to load menu statistics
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
        <div className="space-y-6">
          <CategoryStatusBanner categoryStatuses={categoryStatuses} />

          <section className="space-y-4">
            <AnalyticsSectionHeader
              eyebrow="Dish Statistics"
              title="Recorded Ratings and Feedback"
              description="The customer ratings and written comments that were received for each dish."
              icon={<Star size={17} />}
            />

            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <SummaryStatCard
                title="Dishes"
                value={numberFormat.format(dishSummary.dishCount)}
                description="In the mess catalogue"
                icon={<ChartPie size={17} />}
              />

              <SummaryStatCard
                title="Ratings"
                value={numberFormat.format(dishSummary.totalRatings)}
                description="Across every dish"
                icon={<Star size={17} />}
              />

              <SummaryStatCard
                title="Comments"
                value={numberFormat.format(dishSummary.totalComments)}
                description="Written feedback entries"
                icon={<ChartPie size={17} />}
              />

              <SummaryStatCard
                title="Avg rating"
                value={formatDerivedRating(dishSummary.averageRating)}
                description="Weighted across all dishes"
                icon={<Star size={17} />}
              />
            </div>

            <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
              <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
                <div className="min-w-0">
                  <h3 className="text-base font-semibold leading-6 text-[var(--color-text)]">
                    Select Dish
                  </h3>

                  <p className="mt-1 max-w-xl text-sm leading-5 text-[var(--color-text-secondary)]">
                    The recorded performance of one dish.
                  </p>
                </div>

                <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row sm:items-end">
                  {dishes.length > 0 && (
                    <div className="flex w-full flex-col gap-1.5 sm:w-[18rem] sm:shrink-0">
                      <label
                        htmlFor="dish-statistics-selector"
                        className="sr-only"
                      >
                        Select Dish
                      </label>

                      <select
                        id="dish-statistics-selector"
                        value={selectedDish?.dishId ?? ""}
                        onChange={(event) =>
                          setSelectedDishId(Number(event.target.value))
                        }
                        className="h-11 w-full rounded-lg border border-[var(--color-border)] bg-[var(--color-surface)] px-3 text-sm font-medium text-[var(--color-text)] outline-none transition-colors focus:border-[var(--color-primary)] focus:ring-2 focus:ring-[var(--color-primary)]/20"
                      >
                        {dishes.map((dish) => (
                          <option
                            key={dish.dishId}
                            value={dish.dishId}
                          >
                            {dish.dishName}
                            {dish.active ? "" : " (Inactive)"}
                          </option>
                        ))}
                      </select>
                    </div>
                  )}

                  <AnalyticsViewToggle
                    view={dishView}
                    onViewChange={setDishView}
                  />
                </div>
              </div>

              <div className="mt-4">
                {selectedDish ? (
                  dishView === "cards" ? (
                    <DishAnalyticsCard dish={selectedDish} />
                  ) : (
                    <DishIntelligenceCharts dish={selectedDish} />
                  )
                ) : (
                  <p className="py-6 text-center text-sm text-[var(--color-text-secondary)]">
                    No dishes are available yet.
                  </p>
                )}
              </div>
            </div>
          </section>

          <section className="space-y-4">
            <AnalyticsSectionHeader
              eyebrow="Combination Statistics"
              title="Menu Combination Analytics"
              description="How the two Sabji dishes performed together, and how that changed recently."
              icon={<TrendingUp size={17} />}
            />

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
                      Unable to load combination analytics
                    </h2>

                    <p className="mx-auto mt-2 max-w-md text-sm text-[var(--color-text-secondary)]">
                      {combinationError}
                    </p>
                  </div>

                  <Button
                    type="button"
                    variant="secondary"
                    className="mt-5"
                    onClick={() => void refreshCombinations()}
                  >
                    Try again
                  </Button>
                </Card.Body>
              </Card>
            ) : (
              <CombinationAnalyticsPanel
                statistics={statistics}
                history={history}
                comparison={comparison}
                loading={combinationLoading}
                analysisPeriodDays={savedAnalysisPeriodDays}
              />
            )}
          </section>
        </div>
      )}
    </section>
  );
}
