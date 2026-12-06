import {
  isSupportedAnalysisPeriod,
  DEFAULT_ANALYSIS_PERIOD_DAYS,
} from "@/features/owner/settings/utils";

/**
 * The analysis period that a manual run actually used.
 *
 * A one-time override wins over the saved preference. Without an
 * override the saved preference is used, and a mess without a saved
 * preference falls back to the default of seven days.
 */
export function resolveEffectiveAnalysisPeriod(
  savedAnalysisPeriodDays: number | null | undefined,
  overridePeriodDays: number | null | undefined
): number {
  if (isSupportedAnalysisPeriod(overridePeriodDays)) {
    return overridePeriodDays;
  }

  if (isSupportedAnalysisPeriod(savedAnalysisPeriodDays)) {
    return savedAnalysisPeriodDays;
  }

  return DEFAULT_ANALYSIS_PERIOD_DAYS;
}

/**
 * Whether a one-time override is active.
 *
 * An override that is not one of the supported values is never an
 * active override, so it can never be sent to the backend.
 */
export function hasAnalysisPeriodOverride(
  overridePeriodDays: number | null | undefined
): overridePeriodDays is number {
  return isSupportedAnalysisPeriod(overridePeriodDays);
}

/**
 * The period that a manual run should request.
 *
 * The saved preference is used by not sending a period at all, so the
 * backend resolves it itself.
 */
export function resolveManualAnalysisPeriodRequest(
  overridePeriodDays: number | null | undefined
): number | undefined {
  return hasAnalysisPeriodOverride(overridePeriodDays)
    ? overridePeriodDays
    : undefined;
}
