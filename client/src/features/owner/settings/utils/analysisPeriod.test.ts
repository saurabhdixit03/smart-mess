import { describe, expect, it } from "vitest";

import {
  ANALYSIS_PERIOD_OPTIONS,
  DEFAULT_ANALYSIS_PERIOD_DAYS,
  isSupportedAnalysisPeriod,
  resolveSavedAnalysisPeriod,
} from "./analysisPeriod";

describe("ANALYSIS_PERIOD_OPTIONS", () => {
  it("offers exactly the periods the backend accepts", () => {
    expect([...ANALYSIS_PERIOD_OPTIONS]).toEqual([7, 15, 30]);
  });

  it("defaults to seven days", () => {
    expect(DEFAULT_ANALYSIS_PERIOD_DAYS).toBe(7);
  });
});

describe("isSupportedAnalysisPeriod", () => {
  it("accepts every supported period", () => {
    expect(isSupportedAnalysisPeriod(7)).toBe(true);
    expect(isSupportedAnalysisPeriod(15)).toBe(true);
    expect(isSupportedAnalysisPeriod(30)).toBe(true);
  });

  it("rejects any other value", () => {
    expect(isSupportedAnalysisPeriod(1)).toBe(false);
    expect(isSupportedAnalysisPeriod(14)).toBe(false);
    expect(isSupportedAnalysisPeriod(31)).toBe(false);
    expect(isSupportedAnalysisPeriod(0)).toBe(false);
    expect(isSupportedAnalysisPeriod(null)).toBe(false);
    expect(isSupportedAnalysisPeriod(undefined)).toBe(false);
  });
});

describe("resolveSavedAnalysisPeriod", () => {
  it("returns the saved preference", () => {
    expect(resolveSavedAnalysisPeriod(7)).toBe(7);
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

  it("falls back to the default for an unsupported legacy value", () => {
    expect(resolveSavedAnalysisPeriod(10)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
    expect(resolveSavedAnalysisPeriod(60)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
  });
});
