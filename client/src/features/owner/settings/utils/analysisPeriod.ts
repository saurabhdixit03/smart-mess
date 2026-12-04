import type { AnalysisPeriodDays } from "../types";

/**
 * The analysis periods the owner can save.
 *
 * These are the only values the backend accepts. Anything else is
 * rejected with a validation error.
 */
export const ANALYSIS_PERIOD_OPTIONS: readonly AnalysisPeriodDays[] =
  [7, 15, 30];

/**
 * The analysis period used when a mess has no saved preference.
 *
 * Existing and newly created owners default to seven days.
 */
export const DEFAULT_ANALYSIS_PERIOD_DAYS: AnalysisPeriodDays = 7;

/**
 * Whether a value is one of the supported analysis periods.
 */
export function isSupportedAnalysisPeriod(
  value: number | null | undefined
): value is AnalysisPeriodDays {
  return ANALYSIS_PERIOD_OPTIONS.includes(
    value as AnalysisPeriodDays
  );
}

/**
 * The saved analysis period of a mess.
 *
 * A mess without a saved preference, or with a legacy value that is
 * no longer supported, falls back to the default of seven days.
 */
export function resolveSavedAnalysisPeriod(
  analysisPeriodDays: number | null | undefined
): AnalysisPeriodDays {
  if (isSupportedAnalysisPeriod(analysisPeriodDays)) {
    return analysisPeriodDays;
  }

  return DEFAULT_ANALYSIS_PERIOD_DAYS;
}
