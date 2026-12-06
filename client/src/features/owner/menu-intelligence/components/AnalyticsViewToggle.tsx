import {
  ChartPie,
  LayoutGrid,
} from "lucide-react";

import { Button } from "@/components/common/ui";

export type AnalyticsView = "cards" | "charts";

type AnalyticsViewToggleProps = {
  view: AnalyticsView;
  onViewChange: (view: AnalyticsView) => void;
  disabled?: boolean;
};

/**
 * The switch between the card view and the chart view.
 *
 * Every analytics section of the menu insights uses the same
 * switch, so the dashboard offers one consistent way to change the
 * presentation of the recorded figures.
 */
export default function AnalyticsViewToggle({
  view,
  onViewChange,
  disabled = false,
}: AnalyticsViewToggleProps) {
  return (
    <Button
      type="button"
      variant="outline"
      className="shrink-0"
      disabled={disabled}
      title={
        view === "cards"
          ? "Switch to chart view"
          : "Switch to card view"
      }
      onClick={() =>
        onViewChange(view === "cards" ? "charts" : "cards")
      }
    >
      {view === "cards" ? (
        <ChartPie size={16} aria-hidden="true" />
      ) : (
        <LayoutGrid size={16} aria-hidden="true" />
      )}

      {view === "cards" ? "Chart View" : "Card View"}
    </Button>
  );
}
