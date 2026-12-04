import { beforeEach, describe, expect, it, vi } from "vitest";

const get = vi.fn();
const post = vi.fn();

vi.mock("@/lib/api", () => ({
  default: {
    get: (...args: unknown[]) => get(...args),
    post: (...args: unknown[]) => post(...args),
  },
}));

import { menuIntelligenceApi } from "./menuIntelligence.api";

describe("menuIntelligenceApi", () => {
  beforeEach(() => {
    get.mockClear();
    post.mockClear();
  });

  it("requests the combination suggestions without a session filter", () => {
    menuIntelligenceApi.getCombinationSuggestions();

    expect(get).toHaveBeenCalledWith("/menu-intelligence/combinations");
  });

  it("requests the combination suggestions with a session filter", () => {
    menuIntelligenceApi.getCombinationSuggestions("DINNER");

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/combinations?mealSession=DINNER"
    );
  });

  it("never sends the all filter to the backend", () => {
    menuIntelligenceApi.getCombinationSuggestions("ALL");

    expect(get).toHaveBeenCalledWith("/menu-intelligence/combinations");
  });

  it("requests the statistics with the session and the history window", () => {
    menuIntelligenceApi.getCombinationStatistics("LUNCH", 12);

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/combinations/statistics?mealSession=LUNCH&months=12"
    );
  });

  it("requests the history without parameters when none are given", () => {
    menuIntelligenceApi.getCombinationHistory();

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/combinations/history"
    );
  });

  it("requests the history with only the months", () => {
    menuIntelligenceApi.getCombinationHistory(undefined, 24);

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/combinations/history?months=24"
    );
  });

  it("requests the comparison with a session filter", () => {
    menuIntelligenceApi.getCombinationComparison("LUNCH");

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/combinations/comparison?mealSession=LUNCH"
    );
  });

  it("requests the category statuses", () => {
    menuIntelligenceApi.getCategoryStatuses();

    expect(get).toHaveBeenCalledWith(
      "/menu-intelligence/categories"
    );
  });

  it("runs an analysis without an override", () => {
    menuIntelligenceApi.analyzeMenuIntelligence();

    expect(post).toHaveBeenCalledWith(
      "/menu-intelligence/analyze"
    );
  });

  it("runs an analysis with a one-time period override", () => {
    menuIntelligenceApi.analyzeMenuIntelligence(15);

    expect(post).toHaveBeenCalledWith(
      "/menu-intelligence/analyze?periodDays=15"
    );
  });

  it("forwards every supported override period", () => {
    for (const period of [7, 15, 30]) {
      post.mockClear();

      menuIntelligenceApi.analyzeMenuIntelligence(period);

      expect(post).toHaveBeenCalledWith(
        `/menu-intelligence/analyze?periodDays=${period}`
      );
    }
  });

  it("sends no period so the backend uses the saved preference", () => {
    menuIntelligenceApi.analyzeMenuIntelligence(undefined);

    expect(post).toHaveBeenCalledWith(
      "/menu-intelligence/analyze"
    );
  });
});
