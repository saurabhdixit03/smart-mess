import {
  BarChart3,
  BrainCircuit,
} from "lucide-react";

import { NavLink } from "react-router-dom";

import clsx from "clsx";

import { ROUTES } from "@/constants/routes";

/*
 * The owner routes are relative to the owner portal. The owner
 * route already carries its leading slash, so it is not prefixed
 * again, which would produce a double slash in the link.
 */
const ownerBase = ROUTES.OWNER.replace(/\/$/, "");

const tabs = [
  {
    label: "Statistics & Analytics",
    description:
      "The recorded ratings, feedback, distributions and trends.",
    to: `${ownerBase}/${ROUTES.MENU_INSIGHTS}`,
    icon: BarChart3,
    end: true,
  },
  {
    label: "AI Intelligence",
    description:
      "The AI observations and recommendations for every category.",
    to: `${ownerBase}/${ROUTES.MENU_INSIGHTS_AI}`,
    icon: BrainCircuit,
    end: false,
  },
];

/**
 * The sub-navigation of the menu insights.
 *
 * The statistics and the AI intelligence are separate pages, so the
 * two kinds of information are never stacked on one long screen. The
 * active page is always marked, so the current context is obvious.
 */
export default function MenuInsightsSubNavigation() {
  return (
    <nav
      aria-label="Menu Insights sections"
      className="flex flex-col gap-2 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-1.5 sm:flex-row"
    >
      {tabs.map((tab) => {
        const Icon = tab.icon;

        return (
          <NavLink
            key={tab.to}
            to={tab.to}
            end={tab.end}
            className={({ isActive }) =>
              clsx(
                "flex min-w-0 flex-1 items-center gap-3 rounded-lg px-3 py-2.5 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--color-primary)]/30",
                isActive
                  ? "bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
                  : "text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)]/60 hover:text-[var(--color-text)]"
              )
            }
          >
            {({ isActive }) => (
              <>
                <span
                  aria-hidden="true"
                  className={clsx(
                    "flex h-8 w-8 shrink-0 items-center justify-center rounded-lg",
                    isActive
                      ? "bg-[var(--color-primary)]/10 text-[var(--color-primary)]"
                      : "bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)]"
                  )}
                >
                  <Icon size={16} />
                </span>

                <span className="min-w-0">
                  <span className="block text-sm font-semibold">
                    {tab.label}
                  </span>

                  <span className="mt-0.5 block text-xs leading-4 text-[var(--color-text-secondary)]">
                    {tab.description}
                  </span>
                </span>
              </>
            )}
          </NavLink>
        );
      })}
    </nav>
  );
}
