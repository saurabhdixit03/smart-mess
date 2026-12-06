import type { ReactNode } from "react";

type AnalyticsSectionHeaderProps = {
  eyebrow: string;
  title: string;
  description: string;
  icon: ReactNode;
  actions?: ReactNode;
};

/**
 * The header of one analytics section.
 *
 * Every section of the statistics dashboard uses the same header, so
 * the hierarchy of the page is identical from one section to the
 * next.
 */
export default function AnalyticsSectionHeader({
  eyebrow,
  title,
  description,
  icon,
  actions,
}: AnalyticsSectionHeaderProps) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
      <div className="flex min-w-0 items-start gap-3">
        <span
          aria-hidden="true"
          className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
        >
          {icon}
        </span>

        <div className="min-w-0">
          <p className="text-[11px] font-semibold uppercase tracking-wider text-[var(--color-text-secondary)]">
            {eyebrow}
          </p>

          <h2 className="mt-0.5 text-base font-semibold tracking-tight text-[var(--color-text)]">
            {title}
          </h2>

          <p className="mt-1 max-w-2xl text-sm leading-5 text-[var(--color-text-secondary)]">
            {description}
          </p>
        </div>
      </div>

      {actions && (
        <div className="flex w-full shrink-0 flex-col gap-3 sm:w-auto sm:flex-row sm:items-center">
          {actions}
        </div>
      )}
    </div>
  );
}
