import {
  useState,
  type FormEvent,
} from "react";

import { toast } from "sonner";

import Button from "@/components/common/ui/Button/Button";
import Select from "@/components/common/ui/Select/Select";

import { settingsApi } from "../api";

import {
  ANALYSIS_PERIOD_OPTIONS,
  resolveSavedAnalysisPeriod,
} from "../utils";

import type {
  AnalysisPeriodDays,
  MessSettingsResponse,
  UpdateAnalysisPeriodRequest,
} from "../types";

type AnalysisPeriodFormProps = {
  settings: MessSettingsResponse | null;
  onSuccess: () => Promise<void>;

  /**
   * Reports whether a save is in flight, so the parent can keep the
   * dialog open until the save settles.
   */
  onSavingChange?: (saving: boolean) => void;
};

export default function AnalysisPeriodForm(
  props: AnalysisPeriodFormProps
) {
  const formKey = JSON.stringify([
    props.settings?.settingsId ?? null,
    props.settings?.analysisPeriodDays ?? null,
  ]);

  return (
    <AnalysisPeriodFormContent
      key={formKey}
      {...props}
    />
  );
}

function AnalysisPeriodFormContent({
  settings,
  onSuccess,
  onSavingChange,
}: AnalysisPeriodFormProps) {
  const [analysisPeriodDays, setAnalysisPeriodDays] =
    useState<AnalysisPeriodDays>(() =>
      resolveSavedAnalysisPeriod(
        settings?.analysisPeriodDays
      )
    );

  const [saving, setSaving] = useState(false);

  function updateSaving(next: boolean) {
    setSaving(next);
    onSavingChange?.(next);
  }

  async function handleSubmit(
    event: FormEvent<HTMLFormElement>
  ) {
    event.preventDefault();

    if (saving) {
      return;
    }

    try {
      updateSaving(true);

      const payload: UpdateAnalysisPeriodRequest = {
        analysisPeriodDays,
      };

      const response =
        await settingsApi.updateAnalysisPeriod(payload);

      toast.success(
        response.message ||
          "Analysis period updated successfully."
      );

      await onSuccess();
    } catch (error) {
      console.error(error);

      toast.error(
        error instanceof Error
          ? error.message
          : "Failed to update analysis period."
      );
    } finally {
      updateSaving(false);
    }
  }

  return (
    <form
      onSubmit={handleSubmit}
      className="space-y-6"
    >
      <div>
        <label
          htmlFor="analysis-period-days"
          className="mb-2 block text-sm font-medium"
        >
          Analysis Period
        </label>

        <Select
          id="analysis-period-days"
          fullWidth
          value={String(analysisPeriodDays)}
          disabled={saving}
          onChange={(event) =>
            setAnalysisPeriodDays(
              Number(event.target.value) as AnalysisPeriodDays
            )
          }
        >
          {ANALYSIS_PERIOD_OPTIONS.map((option) => (
            <option
              key={option}
              value={option}
            >
              {option} days
            </option>
          ))}
        </Select>
      </div>

      <p className="text-sm leading-6 text-[var(--color-text-secondary)]">
        The AI analysis uses the last {analysisPeriodDays} completed
        days of customer feedback. A longer period gives the
        analysis more evidence, and a shorter period reacts faster
        to recent changes.
      </p>

      <div className="flex justify-end">
        <Button
          type="submit"
          disabled={saving}
        >
          {saving
            ? "Saving..."
            : "Save Analysis Period"}
        </Button>
      </div>
    </form>
  );
}
