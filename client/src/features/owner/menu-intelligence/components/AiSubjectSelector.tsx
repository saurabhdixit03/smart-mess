import type { ReactNode } from "react";

type AiSubjectSelectorOption = {
  value: string;
  label: string;
  description?: string;
};

type AiSubjectSelectorProps = {
  id: string;
  label: string;
  value: string;
  options: AiSubjectSelectorOption[];
  onChange: (value: string) => void;
  hint?: ReactNode;
  disabled?: boolean;

  /**
   * The width of the control. It lets a selector grow inside a row
   * of controls, or keep its own fixed width when it stands alone.
   */
  widthClassName?: string;
};

/**
 * The selector of the subject of an AI recommendation.
 *
 * Every AI category uses the same control, so the owner changes the
 * subject of a recommendation in the same way for a dish, a
 * combination and an overall meal recommendation.
 *
 * The selector stays visible when only one subject is available, so
 * the owner always sees which subject is shown and where it can be
 * changed. The caller shows the empty state instead when there is no
 * subject at all.
 */
export default function AiSubjectSelector({
  id,
  label,
  value,
  options,
  onChange,
  hint,
  disabled = false,
  widthClassName = "sm:w-[24rem]",
}: AiSubjectSelectorProps) {
  if (options.length === 0) {
    return null;
  }

  return (
    <div
      className={`flex w-full flex-col gap-1.5 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 ${widthClassName}`}
    >
      <label
        htmlFor={id}
        className="text-xs font-semibold tracking-wide text-[var(--color-text-secondary)]"
      >
        {label}
      </label>

      <select
        id={id}
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
        className="h-11 w-full rounded-lg border border-[var(--color-border)] bg-[var(--color-surface)] px-3 text-sm font-medium text-[var(--color-text)] outline-none transition-colors focus:border-[var(--color-primary)] focus:ring-2 focus:ring-[var(--color-primary)]/20 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {options.map((option) => (
          <option
            key={option.value}
            value={option.value}
          >
            {option.label}
          </option>
        ))}
      </select>

      {hint && (
        <p className="text-xs text-[var(--color-text-secondary)]">
          {hint}
        </p>
      )}
    </div>
  );
}
