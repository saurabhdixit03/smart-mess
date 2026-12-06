import {
  CheckCircle2,
  CircleSlash,
  HelpCircle,
} from "lucide-react";

import {
  formatCategoryStatus,
  formatIntelligenceCategory,
  formatRunStatus,
  isCategoryAnalysed,
} from "../utils";

import type {
  IntelligenceCategoryStatus,
  MenuIntelligenceCategoryStatusResponse,
} from "../types";

type CategoryStatusBannerProps = {
  categoryStatuses: MenuIntelligenceCategoryStatusResponse | null;
};

/**
 * The visual treatment of one category status.
 */
function getStatusStyles(status: IntelligenceCategoryStatus["status"]): {
  container: string;
  badge: string;
  icon: typeof CheckCircle2;
} {
  if (isCategoryAnalysed(status)) {
    return {
      container: "border-green-200 bg-green-50",
      badge: "bg-green-100 text-green-700",
      icon: CheckCircle2,
    };
  }

  if (status === "INELIGIBLE") {
    return {
      container: "border-amber-200 bg-amber-50",
      badge: "bg-amber-100 text-amber-700",
      icon: CircleSlash,
    };
  }

  return {
    container: "border-[var(--color-border)] bg-[var(--color-surface-hover)]/40",
    badge: "bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]",
    icon: HelpCircle,
  };
}

export default function CategoryStatusBanner({
  categoryStatuses,
}: CategoryStatusBannerProps) {
  const categories = categoryStatuses?.categories ?? [];

  if (categories.length === 0) {
    return null;
  }

  const runStatus = categoryStatuses?.runStatus ?? null;

  return (
    <section className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-base font-semibold tracking-tight text-[var(--color-text)]">
            Analysis Status
          </h2>

          <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
            Each intelligence category is evaluated independently.
          </p>
        </div>

        <span className="rounded-full border border-[var(--color-border)] bg-[var(--color-surface-hover)] px-2.5 py-1 text-xs font-medium text-[var(--color-text-secondary)]">
          {formatRunStatus(runStatus)}
        </span>
      </div>

      {categoryStatuses?.periodStart &&
        categoryStatuses?.periodEnd && (
          <p className="mt-2 text-xs text-[var(--color-text-secondary)]">
            Analysis period:{" "}
            {categoryStatuses.periodStart} to{" "}
            {categoryStatuses.periodEnd}
          </p>
        )}

      <div className="mt-4 grid grid-cols-1 gap-3 md:grid-cols-3">
        {categories.map((category) => {
          const styles = getStatusStyles(category.status);
          const Icon = styles.icon;

          return (
            <div
              key={category.category}
              className={`rounded-xl border p-3 ${styles.container}`}
            >
              <div className="flex items-start justify-between gap-2">
                <div className="flex min-w-0 items-center gap-2">
                  <Icon
                    size={16}
                    className="shrink-0 text-[var(--color-text-secondary)]"
                    aria-hidden="true"
                  />

                  <p className="min-w-0 text-sm font-semibold text-[var(--color-text)]">
                    {formatIntelligenceCategory(
                      category.category
                    )}
                  </p>
                </div>

                <span
                  className={`shrink-0 rounded-full px-2 py-0.5 text-[11px] font-semibold ${styles.badge}`}
                >
                  {formatCategoryStatus(category.status)}
                </span>
              </div>

              {category.explanation && (
                <p className="mt-2 text-xs leading-5 text-[var(--color-text-secondary)]">
                  {category.explanation}
                </p>
              )}

              {category.skipReason && (
                <p className="mt-1 text-[11px] leading-4 text-[var(--color-text-muted)]">
                  Reason code: {category.skipReason}
                </p>
              )}
            </div>
          );
        })}
      </div>
    </section>
  );
}
