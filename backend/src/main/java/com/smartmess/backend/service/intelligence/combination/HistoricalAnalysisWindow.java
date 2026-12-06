package com.smartmess.backend.service.intelligence.combination;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * A historical analysis window.
 *
 * <p>The window starts on the first day of the earliest included
 * month and ends on the last completed day. The current day is
 * excluded, because its feedback is still incomplete.
 *
 * <p>The window is independent of the saved AI analysis period. The
 * AI period controls how much evidence the model interprets, while
 * the historical window controls how much history the owner can
 * explore.
 *
 * @param startDate the first day of the window
 * @param endDate   the last completed day of the window
 */
public record HistoricalAnalysisWindow(
        LocalDate startDate,
        LocalDate endDate
) {

    /**
     * Builds the window that covers the current calendar month and
     * the preceding months.
     *
     * @param months    the number of calendar months to include
     * @param today     the current day in the application time zone
     * @return the historical window
     */
    public static HistoricalAnalysisWindow ofMonths(
            int months,
            LocalDate today) {

        YearMonth currentMonth = YearMonth.from(today);

        YearMonth earliestMonth = currentMonth.minusMonths(months - 1L);

        LocalDate startDate = earliestMonth.atDay(1);

        /*
         * The current day is excluded, because its feedback is still
         * incomplete.
         */
        LocalDate endDate = today.minusDays(1);

        return new HistoricalAnalysisWindow(startDate, endDate);
    }
}
