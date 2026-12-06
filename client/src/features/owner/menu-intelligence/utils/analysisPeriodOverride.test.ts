import { describe, expect, it } from "vitest";

import { DEFAULT_ANALYSIS_PERIOD_DAYS } from "@/features/owner/settings/utils";

import {
  hasAnalysisPeriodOverride,
  resolveEffectiveAnalysisPeriod,
  resolveManualAnalysisPeriodRequest,
} from "./analysisPeriodOverride";

describe("resolveEffectiveAnalysisPeriod", () => {
  it("uses the override when one is selected", () => {
    expect(resolveEffectiveAnalysisPeriod(7, 15)).toBe(15);
    expect(resolveEffectiveAnalysisPeriod(7, 30)).toBe(30);
    expect(resolveEffectiveAnalysisPeriod(15, 7)).toBe(7);
  });

  it("uses the saved preference without an override", () => {
    expect(resolveEffectiveAnalysisPeriod(15, null)).toBe(15);
    expect(resolveEffectiveAnalysisPeriod(30, null)).toBe(30);
    expect(resolveEffectiveAnalysisPeriod(7, undefined)).toBe(7);
  });

  it("falls back to the default without a saved preference", () => {
    expect(resolveEffectiveAnalysisPeriod(null, null)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
    expect(
      resolveEffectiveAnalysisPeriod(undefined, undefined)
    ).toBe(DEFAULT_ANALYSIS_PERIOD_DAYS);
  });

  it("ignores an unsupported override", () => {
    expect(resolveEffectiveAnalysisPeriod(15, 10)).toBe(15);
    expect(resolveEffectiveAnalysisPeriod(null, 60)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
  });

  it("ignores an unsupported saved preference", () => {
    expect(resolveEffectiveAnalysisPeriod(10, null)).toBe(
      DEFAULT_ANALYSIS_PERIOD_DAYS
    );
  });
});

describe("hasAnalysisPeriodOverride", () => {
  it("recognises an active override", () => {
    expect(hasAnalysisPeriodOverride(7)).toBe(true);
    expect(hasAnalysisPeriodOverride(15)).toBe(true);
    expect(hasAnalysisPeriodOverride(30)).toBe(true);
  });

  it("reports no active override", () => {
    expect(hasAnalysisPeriodOverride(null)).toBe(false);
    expect(hasAnalysisPeriodOverride(undefined)).toBe(false);
    expect(hasAnalysisPeriodOverride(10)).toBe(false);
  });
});

describe("resolveManualAnalysisPeriodRequest", () => {
  it("sends the override period when one is active", () => {
    expect(resolveManualAnalysisPeriodRequest(15)).toBe(15);
    expect(resolveManualAnalysisPeriodRequest(30)).toBe(30);
  });

  it("sends no period so the backend uses the saved preference", () => {
    expect(resolveManualAnalysisPeriodRequest(null)).toBeUndefined();
    expect(resolveManualAnalysisPeriodRequest(undefined)).toBeUndefined();
  });

  it("never sends an unsupported period", () => {
    expect(resolveManualAnalysisPeriodRequest(10)).toBeUndefined();
    expect(resolveManualAnalysisPeriodRequest(60)).toBeUndefined();
  });
});
