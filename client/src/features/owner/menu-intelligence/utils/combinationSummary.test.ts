import { describe, expect, it } from "vitest";

import { buildCombinationSummary, countClassifications } from "./combinationSummary";

import type { MenuCombinationStatistics } from "../types";

function buildEntry(
  overrides: Partial<MenuCombinationStatistics>
): MenuCombinationStatistics {
  return {
    combinationSignature: "LUNCH|1|2",
    mealSession: "LUNCH",
    sabjiOneDishId: 1,
    sabjiOneDishName: "Aloo",
    sabjiTwoDishId: 2,
    sabjiTwoDishName: "Dal",
    menuOccurrences: 3,
    feedbackSubmissions: 2,
    distinctCustomers: 2,
    derivedRatingCount: 2,
    derivedAverageRating: 4,
    oneStarCount: 0,
    twoStarCount: 0,
    threeStarCount: 0,
    fourStarCount: 1,
    fiveStarCount: 1,
    consistencyScore: 0.8,
    performanceClassification: "CONSISTENTLY_POPULAR",
    supportingDishVariations: [],
    overallComments: [],
    pairDishComments: [],
    mealOptionBreakdown: [],
    mealOptionAverageDifference: null,
    ...overrides,
  };
}

/**
 * One entry in the exact shape that the backend returns.
 */
function buildReportedEntry(): MenuCombinationStatistics {
  return buildEntry({
    combinationSignature: "LUNCH|11|12",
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
  });
}

describe("buildCombinationSummary", () => {
  it("counts the combinations", () => {
    const summary = buildCombinationSummary([
      buildEntry({}),
      buildEntry({ combinationSignature: "DINNER|3|4" }),
    ]);

    expect(summary.combinationCount).toBe(2);
  });

  it("sums the recorded counts", () => {
    const summary = buildCombinationSummary([
      buildEntry({
        menuOccurrences: 3,
        feedbackSubmissions: 2,
        distinctCustomers: 2,
        derivedRatingCount: 2,
      }),
      buildEntry({
        combinationSignature: "DINNER|3|4",
        menuOccurrences: 5,
        feedbackSubmissions: 4,
        distinctCustomers: 3,
        derivedRatingCount: 4,
      }),
    ]);

    expect(summary.totalMenuOccurrences).toBe(8);
    expect(summary.totalFeedbackSubmissions).toBe(6);
    expect(summary.totalDistinctCustomers).toBe(5);
    expect(summary.totalDerivedRatings).toBe(6);
  });

  it("weights the average derived rating by the number of ratings", () => {
    const summary = buildCombinationSummary([
      buildEntry({
        derivedAverageRating: 5,
        derivedRatingCount: 3,
      }),
      buildEntry({
        combinationSignature: "DINNER|3|4",
        derivedAverageRating: 2,
        derivedRatingCount: 1,
      }),
    ]);

    // (5 * 3 + 2 * 1) / 4
    expect(summary.averageDerivedRating).toBeCloseTo(4.25, 5);
  });

  it("reports no average without any derived rating", () => {
    const summary = buildCombinationSummary([
      buildEntry({
        derivedAverageRating: null,
        derivedRatingCount: 0,
      }),
    ]);

    expect(summary.averageDerivedRating).toBeNull();
  });

  it("ignores a derived rating without any rating behind it", () => {
    const summary = buildCombinationSummary([
      buildEntry({
        derivedAverageRating: 5,
        derivedRatingCount: 0,
      }),
    ]);

    expect(summary.averageDerivedRating).toBeNull();
    expect(summary.totalDerivedRatings).toBe(0);
  });

  it("returns a zero summary for no statistics", () => {
    const summary = buildCombinationSummary([]);

    expect(summary.combinationCount).toBe(0);
    expect(summary.totalMenuOccurrences).toBe(0);
    expect(summary.averageDerivedRating).toBeNull();
  });

  it("summarises a reported combination in the backend shape", () => {
    const summary = buildCombinationSummary([
      buildReportedEntry(),
      buildEntry({
        combinationSignature: "DINNER|13|14",
        menuOccurrences: 4,
        feedbackSubmissions: 11,
        distinctCustomers: 5,
        derivedRatingCount: 11,
        derivedAverageRating: 4.5,
      }),
    ]);

    expect(summary.combinationCount).toBe(2);
    expect(summary.totalMenuOccurrences).toBe(11);
    expect(summary.totalFeedbackSubmissions).toBe(40);
    expect(summary.totalDistinctCustomers).toBe(13);
    expect(summary.totalDerivedRatings).toBe(40);
    expect(summary.averageDerivedRating).toBeCloseTo(4.0, 5);
  });
});

describe("countClassifications", () => {
  it("counts the combinations of every classification", () => {
    const counts = countClassifications([
      buildEntry({}),
      buildEntry({
        combinationSignature: "DINNER|3|4",
        performanceClassification: "CONSISTENTLY_POOR",
      }),
      buildEntry({
        combinationSignature: "DINNER|5|6",
        performanceClassification: "CONSISTENTLY_POOR",
      }),
    ]);

    const popular = counts.find(
      (entry) =>
        entry.classification === "CONSISTENTLY_POPULAR"
    );
    const poor = counts.find(
      (entry) => entry.classification === "CONSISTENTLY_POOR"
    );

    expect(popular?.count).toBe(1);
    expect(poor?.count).toBe(2);
  });

  it("does not count a combination without a classification", () => {
    const counts = countClassifications([
      buildEntry({ performanceClassification: null }),
    ]);

    expect(counts).toEqual([]);
  });

  it("returns no counts for no statistics", () => {
    expect(countClassifications([])).toEqual([]);
  });
});
