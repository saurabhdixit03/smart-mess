import type { ReactNode } from "react";

import { Card } from "@/components/common/ui";

type SummaryStatCardProps = {
  title: string;
  value: string;
  description: string;
  icon: ReactNode;
};

/**
 * A compact statistics card.
 *
 * It follows the visual language of the owner insights page, so the
 * recorded figures of the menu intelligence page look like the
 * recorded figures of the rest of the owner experience.
 */
export default function SummaryStatCard({
  title,
  value,
  description,
  icon,
}: SummaryStatCardProps) {
  return (
    <Card className="interactive-surface min-w-0 p-3.5 sm:p-4">
      <div className="flex items-center justify-between gap-2">
        <h3 className="min-w-0 text-sm font-medium text-[var(--color-text-secondary)]">
          {title}
        </h3>

        <span
          aria-hidden="true"
          className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
        >
          {icon}
        </span>
      </div>

      <p className="mt-1.5 break-words text-2xl font-bold leading-tight tracking-tight text-[var(--color-text)]">
        {value}
      </p>

      <p className="mt-1 text-xs leading-4 text-[var(--color-text-secondary)]">
        {description}
      </p>
    </Card>
  );
}
