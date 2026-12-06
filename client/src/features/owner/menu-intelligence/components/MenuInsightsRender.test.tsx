import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";

import MenuInsightsSubNavigation from "./MenuInsightsSubNavigation";
import CombinationAnalyticsPanel from "./CombinationAnalyticsPanel";
import CombinationOverviewTable from "./CombinationOverviewTable";
import DishAnalyticsCard from "./DishAnalyticsCard";
import DishAiInsightCard from "./DishAiInsightCard";
import OverallMenuSuggestions from "./OverallMenuSuggestions";
import ClassificationBadge from "./ClassificationBadge";

import type {
  DishIntelligence,
  MenuCombinationStatistics,
  MenuIntelligenceOverview,
} from "../types";

/**
 * The statistics of one combination in the exact shape that the
 * backend returns.
 */
const statistics: MenuCombinationStatistics[] = [
  {
    combinationSignature: "LUNCH|11|12",
    mealSession: "LUNCH",
    sabjiOneDishId: 11,
    sabjiOneDishName: "Matar Paneer",
    sabjiTwoDishId: 12,
    sabjiTwoDishName: "Bhindi Masala",
    menuOccurrences: 7,
    feedbackSubmissions: 29,
    distinctCustomers: 8,
    derivedRatingCount: 29,
    derivedAverageRating: 3.810344827586207,
    oneStarCount: 0,
    twoStarCount: 0,
    threeStarCount: 4,
    fourStarCount: 19,
    fiveStarCount: 6,
    consistencyScore: 0.7260301968608499,
    performanceClassification: "MIXED_OR_INCONCLUSIVE",
    supportingDishVariations: [],
    overallComments: [],
    pairDishComments: [],
    mealOptionBreakdown: [],
    mealOptionAverageDifference: null,
  },
];

const dish: DishIntelligence = {
  dishId: 11,
  dishName: "Matar Paneer",
  active: true,
  totalRatings: 23,
  averageRating: 4.2174,
  oneStarCount: 0,
  twoStarCount: 0,
  threeStarCount: 1,
  fourStarCount: 8,
  fiveStarCount: 14,
  totalComments: 5,
  aiSuggestion: {
    observation: "Customers frequently praise the flavour.",
    recommendation: "Keep the current spice level.",
    priority: "MEDIUM",
  },
};

const overview: MenuIntelligenceOverview = {
  analysis: {
    periodStart: "2026-11-28",
    periodEnd: "2026-12-04",
    completedAt: "2026-12-05T00:00:00",
    suggestionCount: 1,
  },
  suggestions: [
    {
      dishName: null,
      observation: "The overall meal experience is well received.",
      recommendation: "Maintain the current menu balance.",
      priority: "LOW",
    },
  ],
};

describe("menu insights rendering", () => {
  it("renders the sub-navigation with both sections", () => {
    const markup = renderToStaticMarkup(
      <MemoryRouter>
        <MenuInsightsSubNavigation />
      </MemoryRouter>
    );

    /*
     * The ampersand of the label is escaped in the produced markup.
     */
    expect(markup).toContain("Statistics &amp; Analytics");
    expect(markup).toContain("AI Intelligence");

    expect(markup).toContain('href="/owner/menu-insights"');
    expect(markup).toContain('href="/owner/menu-insights/ai"');

    expect(markup).not.toContain('href="//owner');
  });

  it("renders the analytics summary and every tab", () => {
    const markup = renderToStaticMarkup(
      <MemoryRouter>
        <CombinationAnalyticsPanel
          statistics={statistics}
          history={[]}
          comparison={[]}
          loading={false}
          analysisPeriodDays={7}
        />
      </MemoryRouter>
    );

    expect(markup).toContain("Combinations");
    expect(markup).toContain("Servings");
    expect(markup).toContain("Feedback");
    expect(markup).toContain("Customers");
    expect(markup).toContain("Avg derived rating");

    expect(markup).toContain("All figures");
    expect(markup).toContain("Evidence");
    expect(markup).toContain("History");
    expect(markup).toContain("Comparison");

    expect(markup).toContain('role="tablist"');
    expect(markup).toContain('role="tab"');
    expect(markup).toContain('role="tabpanel"');
  });

  it("renders the recorded figures of a combination in the overview", () => {
    const markup = renderToStaticMarkup(
      <CombinationOverviewTable
        statistics={statistics}
        loading={false}
      />
    );

    expect(markup).toContain("Matar Paneer");
    expect(markup).toContain("Bhindi Masala");
    expect(markup).toContain("3.81");
    expect(markup).toContain("Mixed or inconclusive");
    expect(markup).toContain("<caption");
  });

  it("separates the recorded figures from the AI observation", () => {
    const analyticsMarkup = renderToStaticMarkup(
      <DishAnalyticsCard dish={dish} />
    );

    const aiMarkup = renderToStaticMarkup(
      <DishAiInsightCard dish={dish} />
    );

    expect(analyticsMarkup).toContain("Average customer rating");
    expect(analyticsMarkup).toContain("Written comments");
    expect(analyticsMarkup).not.toContain("AI Dish Intelligence");

    expect(aiMarkup).toContain("AI Dish Intelligence");
    expect(aiMarkup).toContain("Customers frequently praise");
    expect(aiMarkup).toContain("Keep the current spice level");
    expect(aiMarkup).not.toContain("Average customer rating");
  });

  it("renders the overall meal suggestions", () => {
    const markup = renderToStaticMarkup(
      <OverallMenuSuggestions
        overview={overview}
        selectedIndex={null}
        onSelectedIndexChange={() => undefined}
      />
    );

    expect(markup).toContain("Overall Meal Insights");
    expect(markup).toContain(
      "The overall meal experience is well received."
    );
  });

  it("marks the classification as a recorded result", () => {
    const markup = renderToStaticMarkup(
      <ClassificationBadge classification="CONSISTENTLY_POPULAR" />
    );

    expect(markup).toContain("Consistently popular");
    expect(markup).toContain(
      "Derived from the recorded ratings, not generated by AI"
    );
  });

  it("shows an empty state without any statistics", () => {
    const markup = renderToStaticMarkup(
      <CombinationOverviewTable statistics={[]} loading={false} />
    );

    expect(markup).toContain("No combination statistics");
  });
});
