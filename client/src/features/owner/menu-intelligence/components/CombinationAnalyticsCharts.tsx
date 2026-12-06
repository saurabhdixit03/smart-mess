import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

import {
  buildCombinationSummary,
  countClassifications,
  formatDerivedRating,
  formatMealSession,
  formatPerformanceClassification,
  formatStatisticsCombinationName,
} from "../utils";

import type {
  MenuCombinationStatistics,
  PerformanceClassification,
} from "../types";

type CombinationAnalyticsChartsProps = {
  statistics: MenuCombinationStatistics[];
  loading: boolean;
};

const numberFormat = new Intl.NumberFormat("en-IN");

/**
 * The colour of a performance classification.
 *
 * The classification is a deterministic result of the recorded data,
 * so it uses the same colours as the classification badge.
 */
function getClassificationColor(
  classification: PerformanceClassification
): string {
  switch (classification) {
    case "CONSISTENTLY_POPULAR":
      return "var(--color-success)";

    case "GENERALLY_POPULAR_BUT_INCONSISTENT":
      return "var(--color-warning)";

    case "CONSISTENTLY_POOR":
      return "var(--color-danger)";

    default:
      return "var(--color-text-secondary)";
  }
}

/**
 * The chart view of the menu combinations.
 *
 * Each chart shows one aspect of the recorded data, so the
 * combinations can be compared at a glance instead of being read
 * row by row.
 */
export default function CombinationAnalyticsCharts({
  statistics,
  loading,
}: CombinationAnalyticsChartsProps) {
  if (loading) {
    return (
      <div
        className="flex min-h-40 items-center justify-center rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)]"
        role="status"
      >
        <p className="text-sm text-[var(--color-text-secondary)]">
          Loading combination charts...
        </p>
      </div>
    );
  }

  if (statistics.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-10 text-center">
        <p className="text-sm font-semibold text-[var(--color-text)]">
          No combination statistics
        </p>

        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-[var(--color-text-secondary)]">
          No combination was served within the selected window and
          session.
        </p>
      </div>
    );
  }

  const summary = buildCombinationSummary(statistics);
  const classificationCounts = countClassifications(statistics);

  const classificationData = classificationCounts.map((entry) => ({
    name: formatPerformanceClassification(entry.classification),
    value: entry.count,
    color: getClassificationColor(entry.classification),
  }));

  /*
   * The distribution of the derived ratings of every combination.
   * The five backend buckets are used, so no rating is lost and no
   * rating is invented.
   */
  const ratingDistribution = [
    { label: "1 star", count: 0 },
    { label: "2 stars", count: 0 },
    { label: "3 stars", count: 0 },
    { label: "4 stars", count: 0 },
    { label: "5 stars", count: 0 },
  ];

  for (const entry of statistics) {
    ratingDistribution[0].count += entry.oneStarCount;
    ratingDistribution[1].count += entry.twoStarCount;
    ratingDistribution[2].count += entry.threeStarCount;
    ratingDistribution[3].count += entry.fourStarCount;
    ratingDistribution[4].count += entry.fiveStarCount;
  }

  const ratingColors = [
    "var(--color-danger)",
    "var(--color-warning)",
    "var(--color-text-secondary)",
    "var(--color-success)",
    "var(--color-primary)",
  ];

  /*
   * The combinations of the current selection, ordered by the
   * derived rating. Only the ones that have a derived rating are
   * shown, because a combination without one has no rating to
   * compare.
   */
  const ratedCombinations = statistics
    .filter(
      (entry) =>
        entry.derivedAverageRating !== null &&
        entry.derivedRatingCount > 0
    )
    .sort(
      (first, second) =>
        (second.derivedAverageRating ?? 0) -
        (first.derivedAverageRating ?? 0)
    );

  const ratingChartData = ratedCombinations.map((entry) => ({
    name: formatStatisticsCombinationName(entry),
    session: formatMealSession(entry.mealSession),
    rating: Number(
      (entry.derivedAverageRating ?? 0).toFixed(2)
    ),
    servings: entry.menuOccurrences,
  }));

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="min-w-0 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
          <h3 className="font-semibold text-[var(--color-text)]">
            Classification split
          </h3>

          <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
            How many combinations fall into each recorded
            classification.
          </p>

          {classificationData.length === 0 ? (
            <p className="flex min-h-52 items-center justify-center text-sm text-[var(--color-text-secondary)]">
              No combination was classified.
            </p>
          ) : (
            <div className="mt-4 grid grid-cols-1 items-center gap-4 sm:grid-cols-2">
              <div className="h-[200px] w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie
                      data={classificationData}
                      dataKey="value"
                      nameKey="name"
                      cx="50%"
                      cy="50%"
                      innerRadius={45}
                      outerRadius={75}
                      paddingAngle={3}
                      stroke="none"
                    >
                      {classificationData.map((entry) => (
                        <Cell
                          key={entry.name}
                          fill={entry.color}
                        />
                      ))}
                    </Pie>

                    <Tooltip
                      formatter={(value, name) => [
                        numberFormat.format(Number(value)),
                        name,
                      ]}
                    />
                  </PieChart>
                </ResponsiveContainer>
              </div>

              <dl className="space-y-2.5">
                {classificationData.map((entry) => (
                  <div
                    key={entry.name}
                    className="flex items-center justify-between gap-3 text-sm"
                  >
                    <dt className="flex min-w-0 items-center gap-2 text-[var(--color-text-secondary)]">
                      <span
                        aria-hidden="true"
                        className="h-2.5 w-2.5 shrink-0 rounded-full"
                        style={{ backgroundColor: entry.color }}
                      />

                      <span className="truncate">{entry.name}</span>
                    </dt>

                    <dd className="shrink-0 text-right font-semibold tabular-nums text-[var(--color-text)]">
                      {numberFormat.format(entry.value)}
                    </dd>
                  </div>
                ))}
              </dl>
            </div>
          )}
        </div>

        <div className="min-w-0 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
          <h3 className="font-semibold text-[var(--color-text)]">
            Derived rating distribution
          </h3>

          <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
            The number of derived ratings in each of the five rating
            levels.
          </p>

          <div className="mt-4 h-[200px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={ratingDistribution}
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
                  formatter={(value) => [
                    numberFormat.format(Number(value)),
                    "Derived ratings",
                  ]}
                />

                <Bar
                  dataKey="count"
                  name="Derived ratings"
                  radius={[6, 6, 0, 0]}
                  maxBarSize={48}
                >
                  {ratingDistribution.map((entry, index) => (
                    <Cell
                      key={entry.label}
                      fill={ratingColors[index]}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>

          <p className="mt-3 text-[11px] leading-4 text-[var(--color-text-secondary)]">
            {numberFormat.format(summary.totalDerivedRatings)}{" "}
            derived ratings across every combination, averaging{" "}
            {formatDerivedRating(summary.averageDerivedRating)}.
          </p>
        </div>
      </div>

      <div className="min-w-0 rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4 sm:p-5">
        <h3 className="font-semibold text-[var(--color-text)]">
          Derived rating by combination
        </h3>

        <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
          The derived rating of every combination, from the highest to
          the lowest.
        </p>

        {ratingChartData.length === 0 ? (
          <p className="flex min-h-52 items-center justify-center text-sm text-[var(--color-text-secondary)]">
            No combination has a derived rating yet.
          </p>
        ) : (
          <div className="mt-4 h-[260px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={ratingChartData}
                layout="vertical"
                margin={{
                  top: 10,
                  right: 24,
                  left: 12,
                  bottom: 5,
                }}
              >
                <CartesianGrid
                  strokeDasharray="3 3"
                  stroke="var(--color-border)"
                  horizontal={false}
                />

                <XAxis
                  type="number"
                  domain={[0, 5]}
                  tick={{ fontSize: 11 }}
                  stroke="var(--color-text-secondary)"
                />

                <YAxis
                  type="category"
                  dataKey="name"
                  width={140}
                  tick={{ fontSize: 11 }}
                  stroke="var(--color-text-secondary)"
                />

                <Tooltip
                  cursor={{
                    fill: "var(--color-surface-hover)",
                  }}
                  formatter={(value, _name, item) => [
                    `${Number(value).toFixed(2)} (${
                      (item?.payload as
                        | { session: string }
                        | undefined)?.session ?? ""
                    })`,
                    "Derived rating",
                  ]}
                />

                <Bar
                  dataKey="rating"
                  name="Derived rating"
                  fill="var(--color-primary)"
                  radius={[0, 6, 6, 0]}
                  maxBarSize={22}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        )}
      </div>
    </div>
  );
}
