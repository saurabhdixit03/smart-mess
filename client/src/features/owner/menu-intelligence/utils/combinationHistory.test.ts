import { describe, expect, it } from "vitest";

import { buildHistorySeries } from "./combinationHistory";

import type { MenuCombinationHistory } from "../types";

function buildEntry(
  overrides: Partial<MenuCombinationHistory>
): MenuCombinationHistory {
  return {
    combinationSignature: "LUNCH|1|2",
    mealSession: "LUNCH",
    month: "2026-01",
    menuOccurrences: 3,
    feedbackSubmissions: 2,
    derivedRatingCount: 2,
    derivedAverageRating: 4,
    oneStarCount: 0,
    twoStarCount: 0,
    threeStarCount: 0,
    fourStarCount: 1,
    fiveStarCount: 1,
    ...overrides,
  };
}

describe("buildHistorySeries", () => {
  it("keeps one series per combination", () => {
    const series = buildHistorySeries([
      buildEntry({ month: "2026-01" }),
      buildEntry({ month: "2026-02" }),
      buildEntry({
        combinationSignature: "LUNCH|3|4",
        month: "2026-01",
      }),
    ]);

    expect(series).toHaveLength(2);
  });

  it("keeps the months of one combination in one series", () => {
    const series = buildHistorySeries([
      buildEntry({ month: "2026-01" }),
      buildEntry({ month: "2026-02" }),
    ]);

    expect(series).toHaveLength(1);
    expect(series[0].points.map((point) => point.month)).toEqual([
      "2026-01",
      "2026-02",
    ]);
  });

  it("separates the lunch and the dinner session", () => {
    const series = buildHistorySeries([
      buildEntry({ mealSession: "LUNCH" }),
      buildEntry({ mealSession: "DINNER" }),
    ]);

    expect(series).toHaveLength(2);
    expect(series[0].mealSession).toBe("LUNCH");
    expect(series[1].mealSession).toBe("DINNER");
  });

  it("never invents a month that was not reported", () => {
    const series = buildHistorySeries([
      buildEntry({ month: "2026-01" }),
      buildEntry({ month: "2026-03" }),
    ]);

    const months = series[0].points.map((point) => point.month);

    expect(months).toEqual(["2026-01", "2026-03"]);
    expect(months).not.toContain("2026-02");
  });

  it("keeps a missing derived rating as null", () => {
    const series = buildHistorySeries([
      buildEntry({ derivedAverageRating: null }),
    ]);

    expect(series[0].points[0].derivedAverageRating).toBeNull();
  });

  it("keeps the reported counts unchanged", () => {
    const series = buildHistorySeries([
      buildEntry({
        menuOccurrences: 7,
        feedbackSubmissions: 4,
        derivedRatingCount: 4,
      }),
    ]);

    const point = series[0].points[0];

    expect(point.menuOccurrences).toBe(7);
    expect(point.feedbackSubmissions).toBe(4);
    expect(point.derivedRatingCount).toBe(4);
  });

  it("returns no series for no history", () => {
    expect(buildHistorySeries([])).toEqual([]);
  });
});
