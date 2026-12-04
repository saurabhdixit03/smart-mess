import { describe, expect, it } from "vitest";

import {
  ANALYSIS_PERIOD_OPTIONS,
  DEFAULT_ANALYSIS_PERIOD_DAYS,
} from "@/features/owner/settings/utils";

import {
  DEFAULT_HISTORY_MONTHS,
  formatCategoryStatus,
  formatCombinationName,
  formatConsistency,
  formatDerivedRating,
  formatHistoryMonth,
  formatIntelligenceCategory,
  formatMealSession,
  formatMealSessionFilter,
  formatPerformanceClassification,
  formatRunStatus,
  formatTrend,
  getTrendDirection,
  hasTrendEvidence,
  HISTORY_MONTH_OPTIONS,
  isCategoryAnalysed,
  MEAL_SESSION_FILTER_OPTIONS,
  resolveSavedAnalysisPeriod,
  totalRatingDistribution,
} from "./combinationFormat";

describe("formatMealSession", () => {
  it("formats a lunch session", () => {
    expect(formatMealSession("LUNCH")).toBe("Lunch");
  });

  it("formats a dinner session", () => {
    expect(formatMealSession("DINNER")).toBe("Dinner");
  });

  it("falls back to all sessions for a missing session", () => {
    expect(formatMealSession(null)).toBe("All sessions");
    expect(formatMealSession(undefined)).toBe("All sessions");
  });
});

describe("formatMealSessionFilter", () => {
  it("formats the all filter", () => {
    expect(formatMealSessionFilter("ALL")).toBe("All");
  });

  it("formats a specific session filter", () => {
    expect(formatMealSessionFilter("LUNCH")).toBe("Lunch");
    expect(formatMealSessionFilter("DINNER")).toBe("Dinner");
  });
});

describe("formatCombinationName", () => {
  it("joins both dish names", () => {
    expect(formatCombinationName("Aloo Gobi", "Paneer Masala")).toBe(
      "Aloo Gobi + Paneer Masala"
    );
  });

  it("uses the available name when one is missing", () => {
    expect(formatCombinationName("Aloo Gobi", null)).toBe("Aloo Gobi");
    expect(formatCombinationName(null, "Paneer Masala")).toBe(
      "Paneer Masala"
    );
  });

  it("falls back to unknown when both names are missing", () => {
    expect(formatCombinationName(null, null)).toBe(
      "Unknown combination"
    );
  });

  it("ignores a blank name", () => {
    expect(formatCombinationName("   ", "Paneer Masala")).toBe(
      "Paneer Masala"
    );
  });
});

describe("formatDerivedRating", () => {
  it("formats a derived rating with two decimals", () => {
    expect(formatDerivedRating(3.8)).toBe("3.80");
    expect(formatDerivedRating(4)).toBe("4.00");
  });

  it("shows a dash for a missing rating", () => {
    expect(formatDerivedRating(null)).toBe("—");
    expect(formatDerivedRating(undefined)).toBe("—");
  });
});

describe("formatConsistency", () => {
  it("formats a consistency score as a percentage", () => {
    expect(formatConsistency(0.82)).toBe("82%");
    expect(formatConsistency(1)).toBe("100%");
  });

  it("shows a dash for an undefined consistency", () => {
    expect(formatConsistency(null)).toBe("—");
  });
});

describe("formatPerformanceClassification", () => {
  it("formats every classification", () => {
    expect(
      formatPerformanceClassification("CONSISTENTLY_POPULAR")
    ).toBe("Consistently popular");

    expect(
      formatPerformanceClassification(
        "GENERALLY_POPULAR_BUT_INCONSISTENT"
      )
    ).toBe("Popular but inconsistent");

    expect(
      formatPerformanceClassification("CONSISTENTLY_POOR")
    ).toBe("Consistently poor");

    expect(
      formatPerformanceClassification("MIXED_OR_INCONCLUSIVE")
    ).toBe("Mixed or inconclusive");
  });

  it("reports an unclassified combination", () => {
    expect(formatPerformanceClassification(null)).toBe(
      "Not classified"
    );
  });
});

describe("formatTrend", () => {
  it("formats every trend", () => {
    expect(formatTrend("IMPROVED")).toBe("Improved");
    expect(formatTrend("DECLINED")).toBe("Declined");
    expect(formatTrend("STABLE")).toBe("Stable");
    expect(formatTrend("INSUFFICIENT_DATA")).toBe("Not enough data");
  });

  it("reports that a trend without evidence cannot be shown", () => {
    expect(hasTrendEvidence("IMPROVED")).toBe(true);
    expect(hasTrendEvidence("STABLE")).toBe(true);
    expect(hasTrendEvidence("INSUFFICIENT_DATA")).toBe(false);
  });
});

describe("formatRunStatus", () => {
  it("formats every run status", () => {
    expect(formatRunStatus("SUCCESS")).toBe("Analysis complete");
    expect(formatRunStatus("INSUFFICIENT_DATA")).toBe(
      "Not enough data"
    );
    expect(formatRunStatus("FAILED")).toBe("Analysis failed");
    expect(formatRunStatus("IN_PROGRESS")).toBe(
      "Analysis in progress"
    );
  });

  it("reports when no analysis has run", () => {
    expect(formatRunStatus(null)).toBe("No analysis yet");
  });
});

describe("formatIntelligenceCategory", () => {
  it("formats every category", () => {
    expect(formatIntelligenceCategory("DISH")).toBe(
      "Dish Intelligence"
    );
    expect(formatIntelligenceCategory("OVERALL_MEAL")).toBe(
      "Overall Meal Intelligence"
    );
    expect(formatIntelligenceCategory("MENU_COMBINATION")).toBe(
      "Menu Combination Intelligence"
    );
  });
});

describe("formatCategoryStatus", () => {
  it("formats every category status", () => {
    expect(formatCategoryStatus("ELIGIBLE")).toBe("Analysed");
    expect(formatCategoryStatus("INELIGIBLE")).toBe("Skipped");
    expect(formatCategoryStatus("NOT_EVALUATED")).toBe(
      "Not evaluated"
    );
  });

  it("reports whether a category was analysed", () => {
    expect(isCategoryAnalysed("ELIGIBLE")).toBe(true);
    expect(isCategoryAnalysed("INELIGIBLE")).toBe(false);
    expect(isCategoryAnalysed("NOT_EVALUATED")).toBe(false);
  });
});

describe("getTrendDirection", () => {
  it("reports the direction of a trend with evidence", () => {
    expect(getTrendDirection("IMPROVED")).toBe("up");
    expect(getTrendDirection("DECLINED")).toBe("down");
    expect(getTrendDirection("STABLE")).toBe("flat");
  });

  it("reports no direction when there is no evidence", () => {
    expect(getTrendDirection("INSUFFICIENT_DATA")).toBe("none");
  });
});

describe("formatHistoryMonth", () => {
  it("formats a reported month", () => {
    expect(formatHistoryMonth("2026-01")).toBe("Jan 26");
    expect(formatHistoryMonth("2026-12")).toBe("Dec 26");
  });

  it("formats every month of the seeded history window", () => {
    expect(formatHistoryMonth("2026-09")).toBe("Sept 26");
    expect(formatHistoryMonth("2026-10")).toBe("Oct 26");
    expect(formatHistoryMonth("2026-11")).toBe("Nov 26");
  });

  it("returns the raw value for an unexpected month", () => {
    expect(formatHistoryMonth("not-a-month")).toBe("not-a-month");
    expect(formatHistoryMonth("2026-13")).toBe("2026-13");
  });
});

describe("totalRatingDistribution", () => {
  it("adds the five buckets", () => {
    expect(
      totalRatingDistribution(0, 1, 2, 3, 1)
    ).toBe(7);
  });

  it("is zero when there is no evidence", () => {
    expect(
      totalRatingDistribution(0, 0, 0, 0, 0)
    ).toBe(0);
  });
});

describe("resolveSavedAnalysisPeriod", () => {
  it("returns the saved preference", () => {
    expect(resolveSavedAnalysisPeriod(15)).toBe(15);
    expect(resolveSavedAnalysisPeriod(30)).toBe(30);
  });

  it("falls back to the default for a mess without a preference", () => {
    expect(resolveSavedAnalysisPeriod(null)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
    expect(resolveSavedAnalysisPeriod(undefined)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
  });
});

describe("the supported options", () => {
  it("offers exactly the supported history windows", () => {
    expect([...HISTORY_MONTH_OPTIONS]).toEqual([6, 12, 24]);
    expect(DEFAULT_HISTORY_MONTHS).toBe(6);
  });

  it("offers exactly the supported meal session filters", () => {
    expect([...MEAL_SESSION_FILTER_OPTIONS]).toEqual([
      "ALL",
      "LUNCH",
      "DINNER",
    ]);
  });

  it("offers exactly the supported analysis periods", () => {
    expect([...ANALYSIS_PERIOD_OPTIONS]).toEqual([7, 15, 30]);
  });
});
