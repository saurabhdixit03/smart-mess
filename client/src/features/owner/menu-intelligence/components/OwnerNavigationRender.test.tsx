import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";

import SidebarItem from "@/components/common/layout/Sidebar/SidebarItem";
import { ownerNavigation } from "@/config/navigation";

import { BrainCircuit, BarChart3 } from "lucide-react";

describe("owner navigation", () => {
  it("keeps the insights item and adds the menu insights item", () => {
    const labels = ownerNavigation.map(
      (item) => item.label
    );

    expect(labels).toContain("Insights");
    expect(labels).toContain("Menu Insights");
    expect(labels).not.toContain("Menu Intelligence");
  });

  it("keeps the insights item pointing at the business insights", () => {
    const insights = ownerNavigation.find(
      (item) => item.label === "Insights"
    );

    expect(insights?.path).toBe("insights");
    expect(insights?.icon).toBe(BarChart3);
  });

  it("points the menu insights item at the new route", () => {
    const menuInsights = ownerNavigation.find(
      (item) => item.label === "Menu Insights"
    );

    expect(menuInsights?.path).toBe("menu-insights");
    expect(menuInsights?.icon).toBe(BrainCircuit);
    expect(menuInsights?.matchPrefix).toBe(true);
  });

  it("marks the menu insights item active on its own sub page", () => {
    const menuInsights = ownerNavigation.find(
      (item) => item.label === "Menu Insights"
    )!;

    const markup = renderToStaticMarkup(
      <MemoryRouter initialEntries={["/owner/menu-insights/ai"]}>
        <SidebarItem
          label={menuInsights.label}
          path={`/owner/${menuInsights.path}`}
          icon={menuInsights.icon}
          matchPrefix={menuInsights.matchPrefix}
        />
      </MemoryRouter>
    );

    expect(markup).toContain(
      "bg-[var(--color-primary)] text-white"
    );
  });

  it("does not mark a plain item active on an unrelated route", () => {
    const insights = ownerNavigation.find(
      (item) => item.label === "Insights"
    )!;

    const markup = renderToStaticMarkup(
      <MemoryRouter initialEntries={["/owner/menu-insights/ai"]}>
        <SidebarItem
          label={insights.label}
          path={`/owner/${insights.path}`}
          icon={insights.icon}
        />
      </MemoryRouter>
    );

    expect(markup).not.toContain(
      "bg-[var(--color-primary)] text-white"
    );
  });
});
