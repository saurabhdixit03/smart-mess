package com.smartmess.backend.service.intelligence;

import java.time.LocalDate;

/**
 * A resolved menu intelligence analysis period.
 *
 * The current and previous windows always have the same length and
 * never overlap. The current window ends on the last completed day, so
 * partial current-day feedback is never included.
 *
 * @param periodDays    the length of each window in days
 * @param currentStart  first day of the current window
 * @param currentEnd    last completed day, and last day of the current window
 * @param previousStart first day of the previous window
 * @param previousEnd   last day of the previous window
 */
public record AnalysisPeriod(

        int periodDays,

        LocalDate currentStart,

        LocalDate currentEnd,

        LocalDate previousStart,

        LocalDate previousEnd
) {
}
