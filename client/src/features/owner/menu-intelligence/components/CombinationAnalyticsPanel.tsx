import { useMemo, useState } from "react";

import {
  BarChart3,
  MessageSquareText,
  Star,
  TrendingUp,
  Users,
  Utensils,
} from "lucide-react";

import AnalyticsViewToggle, {
  type AnalyticsView,
} from "./AnalyticsViewToggle";
import CombinationAnalyticsCards from "./CombinationAnalyticsCards";
import CombinationAnalyticsCharts from "./CombinationAnalyticsCharts";
import CombinationClassificationSummary from "./CombinationClassificationSummary";
import CombinationDetailCards from "./CombinationDetailCards";
import CombinationOverviewTable from "./CombinationOverviewTable";
import SummaryStatCard from "./SummaryStatCard";

import {
  buildCombinationSummary,
  countClassifications,
  formatDerivedRating,
} from "../utils";

import type {
  MenuCombinationComparison,
  MenuCombinationHistory,
  MenuCombinationStatistics,
} from "../types";

import CombinationComparisonPanel from "./CombinationComparisonPanel";
import CombinationHistoryChart from "./CombinationHistoryChart";

type CombinationAnalyticsPanelProps = {
  statistics: MenuCombinationStatistics[];
  history: MenuCombinationHistory[];
  comparison: MenuCombinationComparison[];
  loading: boolean;
  analysisPeriodDays: number | null;
};

/**
 * The supporting views of the combination analytics.
 *
 * The summary, the cards and the charts answer the common
 * questions. These views hold the longer evidence, so they stay
 * available without lengthening the dashboard.
 */
type DetailTab =
  | "table"
  | "evidence"
  | "history"
  | "comparison";

const detailTabs: {
  id: DetailTab;
  label: string;
  description: string;
}[] = [
  {
    id: "table",
    label: "All figures",
    description:
      "Every recorded figure of every combination in one table.",
  },
  {
    id: "evidence",
    label: "Evidence",
    description:
      "The rating distribution, the supporting dishes, the meal options and the recorded comments of each combination.",
  },
  {
    id: "history",
    label: "History",
    description:
      "The monthly performance of each combination over the selected history window.",
  },
  {
    id: "comparison",
    label: "Comparison",
    description:
      "The current analysis period against the equally long window before it.",
  },
];

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The statistics and analytics of the menu combinations.
 *
 * The summary, the cards and the charts follow the same pattern as
 * the dish statistics, so the dashboard offers one consistent way to
 * read the recorded figures. The longer evidence stays behind the
 * supporting views.
 */
export default function CombinationAnalyticsPanel({
  statistics,
  history,
  comparison,
  loading,
  analysisPeriodDays,
}: CombinationAnalyticsPanelProps) {
  const [view, setView] = useState<AnalyticsView>("cards");

  const [activeTab, setActiveTab] =
    useState<DetailTab>("table");

  const summary = useMemo(
    () => buildCombinationSummary(statistics),
    [statistics]
  );

  const classificationCounts = useMemo(
    () => countClassifications(statistics),
    [statistics]
  );

  const activeTabDescription =
    detailTabs.find((tab) => tab.id === activeTab)?.description ?? "";

  return (
    <section className="space-y-4">
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-3 xl:grid-cols-5">
        <SummaryStatCard
          title="Combinations"
          value={numberFormat.format(summary.combinationCount)}
          description="Tracked in this selection"
          icon={<Utensils size={17} />}
        />

        <SummaryStatCard
          title="Servings"
          value={numberFormat.format(summary.totalMenuOccurrences)}
          description="Distinct menus served"
          icon={<BarChart3 size={17} />}
        />

        <SummaryStatCard
          title="Feedback"
          value={numberFormat.format(summary.totalFeedbackSubmissions)}
          description="Distinct submissions"
          icon={<MessageSquareText size={17} />}
        />

        <SummaryStatCard
          title="Customers"
          value={numberFormat.format(summary.totalDistinctCustomers)}
          description="Distinct customers"
          icon={<Users size={17} />}
        />

        <SummaryStatCard
          title="Avg derived rating"
          value={formatDerivedRating(summary.averageDerivedRating)}
          description={`from ${numberFormat.format(
            summary.totalDerivedRatings
          )} derived ratings`}
          icon={<Star size={17} />}
        />
      </div>

      <CombinationClassificationSummary
        counts={classificationCounts}
        total={summary.combinationCount}
      />

      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div className="min-w-0">
            <h3 className="text-base font-semibold leading-6 text-[var(--color-text)]">
              Combination Performance
            </h3>

            <p className="mt-1 max-w-xl text-sm leading-5 text-[var(--color-text-secondary)]">
              {view === "cards"
                ? "The recorded figures of every combination, compared as a grid."
                : "How the recorded figures of the combinations compare."}
            </p>
          </div>

          <AnalyticsViewToggle
            view={view}
            onViewChange={setView}
            disabled={loading}
          />
        </div>

        <div className="mt-4">
          {view === "cards" ? (
            <CombinationAnalyticsCards
              statistics={statistics}
              loading={loading}
            />
          ) : (
            <CombinationAnalyticsCharts
              statistics={statistics}
              loading={loading}
            />
          )}
        </div>
      </div>

      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]">
        <div
          role="tablist"
          aria-label="Menu combination supporting views"
          className="flex flex-wrap gap-1 border-b border-[var(--color-border)] p-1.5"
        >
          {detailTabs.map((tab) => {
            const isActive = tab.id === activeTab;

            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                id={`combination-tab-${tab.id}`}
                aria-selected={isActive}
                aria-controls={`combination-panel-${tab.id}`}
                tabIndex={isActive ? 0 : -1}
                onClick={() => setActiveTab(tab.id)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--color-primary)]/30 ${
                  isActive
                    ? "bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
                    : "text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)]/60 hover:text-[var(--color-text)]"
                }`}
              >
                {tab.id === "comparison" && (
                  <TrendingUp size={15} aria-hidden="true" />
                )}

                {tab.label}
              </button>
            );
          })}
        </div>

        <div className="p-4">
          <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
            {activeTabDescription}
          </p>

          <div
            role="tabpanel"
            id={`combination-panel-${activeTab}`}
            aria-labelledby={`combination-tab-${activeTab}`}
            className="mt-3"
          >
            {activeTab === "table" && (
              <CombinationOverviewTable
                statistics={statistics}
                loading={loading}
              />
            )}

            {activeTab === "evidence" && (
              <CombinationDetailCards
                statistics={statistics}
                loading={loading}
              />
            )}

            {activeTab === "history" && (
              <CombinationHistoryChart
                history={history}
                loading={loading}
              />
            )}

            {activeTab === "comparison" && (
              <CombinationComparisonPanel
                comparison={comparison}
                loading={loading}
                analysisPeriodDays={analysisPeriodDays}
              />
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
