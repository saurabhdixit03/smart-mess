import {
  MessageSquareText,
  Star,
  Utensils,
} from "lucide-react";

import type { DishIntelligence } from "../types";

type DishAnalyticsCardProps = {
  dish: DishIntelligence;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The recorded statistics of one dish.
 *
 * Every figure in this card is a measurement of the received
 * feedback. The AI interpretation of the same dish is presented
 * separately, so a measurement is never read as an AI judgement.
 */
export default function DishAnalyticsCard({
  dish,
}: DishAnalyticsCardProps) {
  const averageRating =
    dish.averageRating !== null
      ? dish.averageRating.toFixed(1)
      : "—";

  return (
    <section className="min-w-0 space-y-3 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex min-w-0 items-center gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
            <Utensils size={19} aria-hidden="true" />
          </div>

          <div className="min-w-0">
            <h3 className="break-words text-base font-semibold tracking-tight text-[var(--color-text)]">
              {dish.dishName}
            </h3>

            <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
              Recorded ratings and customer feedback
            </p>
          </div>
        </div>

        <span
          className={`shrink-0 rounded-full border px-2.5 py-1 text-xs font-medium ${
            dish.active
              ? "border-green-200 bg-green-50 text-green-700"
              : "border-[var(--color-border)] bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]"
          }`}
        >
          {dish.active ? "Active" : "Inactive"}
        </span>
      </div>

      <div className="grid grid-cols-2 gap-3">
        <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-4">
          <p className="text-xs text-[var(--color-text-secondary)]">
            Average customer rating
          </p>

          <div className="mt-2 flex items-center gap-2">
            <Star
              size={21}
              className="fill-amber-400 text-amber-400"
              aria-hidden="true"
            />

            <span className="text-2xl font-bold tracking-tight text-[var(--color-text)]">
              {averageRating}
            </span>

            <span className="text-sm text-[var(--color-text-secondary)]">
              / 5
            </span>
          </div>

          <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
            {numberFormat.format(dish.totalRatings)}{" "}
            {dish.totalRatings === 1 ? "rating" : "ratings"}
          </p>
        </div>

        <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface-hover)]/40 p-4">
          <p className="text-xs text-[var(--color-text-secondary)]">
            Written comments
          </p>

          <div className="mt-2 flex items-center gap-2">
            <MessageSquareText
              size={20}
              className="text-[var(--color-text-secondary)]"
              aria-hidden="true"
            />

            <span className="text-2xl font-bold tracking-tight text-[var(--color-text)]">
              {numberFormat.format(dish.totalComments)}
            </span>
          </div>

          <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
            Customer feedback entries
          </p>
        </div>
      </div>

      <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
        These figures are the recorded customer ratings and comments of
        this dish.
      </p>
    </section>
  );
}
