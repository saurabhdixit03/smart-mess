import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

import { buildHistorySeries } from "../utils";

import type {
  MenuCombinationHistory,
} from "../types";

type CombinationHistoryChartProps = {
  history: MenuCombinationHistory[];
  loading: boolean;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The historical chart of every combination.
 *
 * Each combination keeps its own month series, so the chart never
 * mixes the months of two different combinations and never invents a
 * month that the backend did not report.
 */
export default function CombinationHistoryChart({
  history,
  loading,
}: CombinationHistoryChartProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination history...
        </p>
      </div>
    );
  }

  const series = buildHistorySeries(history);

  if (series.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-10 text-center">
        <p className="text-sm font-semibold text-[var(--color-text)]">
          No historical data
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          No combination was served within the selected history window.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {series.map((entry) => (
        <div
          key={`${entry.combinationSignature}-${entry.mealSession}`}
          className="min-w-0 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5"
        >
          <div className="mb-4">
            <h3 className="text-sm font-semibold text-[var(--color-text)]">
              {entry.label}
            </h3>

            <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
              Monthly servings, feedback submissions and derived rating.
              Months without data are left blank.
            </p>
          </div>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            <div className="h-[240px] w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={entry.points}
                  margin={{
                    top: 10,
                    right: 8,
                    left: -15,
                    bottom: 5,
                  }}
                >
                  <CartesianGrid
                    strokeDasharray="3 3"
                    stroke="var(--color-border)"
                    vertical={false}
                  />

                  <XAxis
                    dataKey="label"
                    tick={{ fontSize: 11 }}
                    stroke="var(--color-text-secondary)"
                    interval={0}
                  />

                  <YAxis
                    allowDecimals={false}
                    tick={{ fontSize: 11 }}
                    stroke="var(--color-text-secondary)"
                  />

                  <Tooltip
                    cursor={{
                      fill: "var(--color-surface-hover)",
                    }}
                    formatter={(value, name) => [
                      numberFormat.format(Number(value)),
                      name,
                    ]}
                  />

                  <Legend
                    verticalAlign="bottom"
                    height={36}
                    wrapperStyle={{ fontSize: "11px" }}
                  />

                  <Bar
                    dataKey="menuOccurrences"
                    name="Servings"
                    fill="var(--color-primary)"
                    radius={[6, 6, 0, 0]}
                    maxBarSize={38}
                  />

                  <Bar
                    dataKey="feedbackSubmissions"
                    name="Feedback"
                    fill="var(--color-success)"
                    radius={[6, 6, 0, 0]}
                    maxBarSize={38}
                  />
                </BarChart>
              </ResponsiveContainer>
            </div>

            <div className="h-[240px] w-full">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart
                  data={entry.points}
                  margin={{
                    top: 10,
                    right: 8,
                    left: -15,
                    bottom: 5,
                  }}
                >
                  <CartesianGrid
                    strokeDasharray="3 3"
                    stroke="var(--color-border)"
                    vertical={false}
                  />

                  <XAxis
                    dataKey="label"
                    tick={{ fontSize: 11 }}
                    stroke="var(--color-text-secondary)"
                    interval={0}
                  />

                  <YAxis
                    domain={[0, 5]}
                    tick={{ fontSize: 11 }}
                    stroke="var(--color-text-secondary)"
                  />

                  <Tooltip
                    formatter={(value) => [
                      value === null
                        ? "—"
                        : Number(value).toFixed(2),
                      "Derived rating",
                    ]}
                  />

                  <Line
                    type="monotone"
                    dataKey="derivedAverageRating"
                    name="Derived rating"
                    stroke="var(--color-warning)"
                    strokeWidth={2}
                    dot={{ r: 3 }}
                    connectNulls={false}
                    isAnimationActive={false}
                  />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      ))}

      <p className="text-xs leading-5 text-[var(--color-text-secondary)]">
        Only months that contain data are shown. A missing month means
        the combination was not reported for that month, which is
        different from a month with no feedback.
      </p>
    </div>
  );
}
