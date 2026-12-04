package com.smartmess.backend.service.intelligence.combination;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Compares the current analysis window with the preceding window.
 *
 * <p>The comparison considers the union of the combinations that were
 * observed in either window. A combination that was only served in
 * the previous window is therefore still reported, so a combination
 * that stopped being served is never silently dropped.
 *
 * <p>When either window has no derived ratings for a combination, the
 * trend is INSUFFICIENT_DATA. A trend is never invented from a window
 * without evidence.
 */
@Component
public class MenuCombinationComparisonCalculator {

    /**
     * The threshold for a meaningful change in the derived average
     * rating. It matches the threshold used by the dish intelligence
     * trend, so both trends are read the same way.
     */
    public static final double TREND_THRESHOLD = 0.25;

    /**
     * The trend used when either window has no derived ratings.
     */
    public static final String TREND_INSUFFICIENT_DATA =
            "INSUFFICIENT_DATA";

    /**
     * The trend used when the derived average rating improved.
     */
    public static final String TREND_IMPROVED = "IMPROVED";

    /**
     * The trend used when the derived average rating declined.
     */
    public static final String TREND_DECLINED = "DECLINED";

    /**
     * The trend used when the derived average rating held steady.
     */
    public static final String TREND_STABLE = "STABLE";

    /**
     * Compares the two windows.
     *
     * @param currentSummaries  the summaries of the current window
     * @param previousSummaries the summaries of the previous window
     * @return one comparison per combination in the union of both
     *         windows
     */
    public List<MenuCombinationComparison> compare(
            List<MenuCombinationSummary> currentSummaries,
            List<MenuCombinationSummary> previousSummaries) {

        Map<String, MenuCombinationSummary> currentByKey =
                indexByKey(currentSummaries);

        Map<String, MenuCombinationSummary> previousByKey =
                indexByKey(previousSummaries);

        Map<String, MenuCombinationSummary> union = new LinkedHashMap<>();

        union.putAll(currentByKey);
        union.putAll(previousByKey);

        List<MenuCombinationComparison> result = new ArrayList<>();

        for (Map.Entry<String, MenuCombinationSummary> entry
                : union.entrySet()) {

            MenuCombinationSummary current =
                    currentByKey.get(entry.getKey());

            MenuCombinationSummary previous =
                    previousByKey.get(entry.getKey());

            /*
             * The display details are taken from whichever window has
             * the combination.
             */
            MenuCombinationSummary reference =
                    current != null ? current : previous;

            result.add(new MenuCombinationComparison(
                    reference.combinationKey(),
                    reference.mealSession(),
                    reference.sabjiOneDishName(),
                    reference.sabjiTwoDishName(),
                    current == null
                            ? null
                            : toWindowStatistics(current),
                    previous == null
                            ? null
                            : toWindowStatistics(previous),
                    determineTrend(current, previous)
            ));
        }

        return List.copyOf(result);
    }

    /**
     * Determines the trend between the two windows.
     *
     * <p>A missing window, or a window without derived ratings, has no
     * evidence to compare and therefore has no trend.
     */
    private String determineTrend(
            MenuCombinationSummary current,
            MenuCombinationSummary previous) {

        if (current == null || previous == null) {
            return TREND_INSUFFICIENT_DATA;
        }

        if (current.derivedRatingCount() == 0
                || previous.derivedRatingCount() == 0) {

            return TREND_INSUFFICIENT_DATA;
        }

        Double currentAverage = current.derivedAverageRating();
        Double previousAverage = previous.derivedAverageRating();

        if (currentAverage == null || previousAverage == null) {
            return TREND_INSUFFICIENT_DATA;
        }

        double difference = currentAverage - previousAverage;

        if (difference >= TREND_THRESHOLD) {
            return TREND_IMPROVED;
        }

        if (difference <= -TREND_THRESHOLD) {
            return TREND_DECLINED;
        }

        return TREND_STABLE;
    }

    private MenuCombinationComparisonWindow toWindowStatistics(
            MenuCombinationSummary summary) {

        return new MenuCombinationComparisonWindow(
                summary.menuOccurrences(),
                summary.feedbackSubmissions(),
                summary.derivedRatingCount(),
                summary.derivedAverageRating()
        );
    }

    private Map<String, MenuCombinationSummary> indexByKey(
            List<MenuCombinationSummary> summaries) {

        Map<String, MenuCombinationSummary> result = new LinkedHashMap<>();

        if (summaries == null) {
            return result;
        }

        for (MenuCombinationSummary summary : summaries) {

            if (summary == null || summary.combinationKey() == null) {
                continue;
            }

            result.putIfAbsent(summary.combinationKey(), summary);
        }

        return result;
    }
}
