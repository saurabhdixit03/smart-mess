import {
  RotateCcw,
  Sparkles,
} from "lucide-react";

import { Button, Select } from "@/components/common/ui";

import { ANALYSIS_PERIOD_OPTIONS } from "@/features/owner/settings/utils";

import { hasAnalysisPeriodOverride } from "../utils";

type AnalysisPeriodOverrideProps = {
  savedAnalysisPeriodDays: number | null;
  overridePeriodDays: number | null;
  onOverrideChange: (overridePeriodDays: number | null) => void;
  disabled?: boolean;
};

/**
 * The one-time analysis period override.
 *
 * The override applies to the next manual analysis run only. It is
 * never saved as the owner preference, so the saved preference is
 * unchanged by using it.
 */
export default function AnalysisPeriodOverride({
  savedAnalysisPeriodDays,
  overridePeriodDays,
  onOverrideChange,
  disabled = false,
}: AnalysisPeriodOverrideProps) {
  const overrideActive = hasAnalysisPeriodOverride(
    overridePeriodDays
  );

  const savedPeriodLabel =
    savedAnalysisPeriodDays !== null
      ? `${savedAnalysisPeriodDays} days`
      : "7 days (default)";

  return (
    <div className="flex w-full flex-col gap-1.5 sm:w-auto">
      <label
        htmlFor="analysis-period-override"
        className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
      >
        Analysis Period
      </label>

      <div className="flex items-center gap-2">
        <Select
          id="analysis-period-override"
          inputSize="sm"
          value={
            overrideActive
              ? String(overridePeriodDays)
              : "SAVED"
          }
          disabled={disabled}
          onChange={(event) => {
            const value = event.target.value;

            onOverrideChange(
              value === "SAVED"
                ? null
                : Number(value)
            );
          }}
          className={
            overrideActive
              ? "border-amber-300 bg-amber-50 text-amber-900"
              : undefined
          }
        >
          <option value="SAVED">
            Saved preference ({savedPeriodLabel})
          </option>

          {ANALYSIS_PERIOD_OPTIONS.map((option) => (
            <option key={option} value={option}>
              {option} days (one-time)
            </option>
          ))}
        </Select>

        {overrideActive && (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled={disabled}
            title="Use the saved analysis period again"
            onClick={() => onOverrideChange(null)}
          >
            <RotateCcw size={14} aria-hidden="true" />
            Reset to saved preference
          </Button>
        )}
      </div>

      {overrideActive ? (
        <p className="flex items-center gap-1.5 text-xs font-medium text-amber-700">
          <Sparkles size={13} aria-hidden="true" />
          One-time override — not saved
        </p>
      ) : (
        <p className="text-xs text-[var(--color-text-secondary)]">
          Uses the saved preference ({savedPeriodLabel}).
        </p>
      )}
    </div>
  );
}
