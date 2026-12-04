package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class HistoricalAnalysisWindowTest {

    @Test
    void shouldStartOnTheFirstDayOfTheEarliestMonth() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        6,
                        LocalDate.of(2026, 12, 3));

        assertEquals(
                LocalDate.of(2026, 7, 1),
                window.startDate());
    }

    @Test
    void shouldEndOnTheLastCompletedDay() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        6,
                        LocalDate.of(2026, 12, 3));

        assertEquals(
                LocalDate.of(2026, 12, 2),
                window.endDate());
    }

    @Test
    void shouldExcludeTheCurrentDay() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        6,
                        LocalDate.of(2026, 12, 3));

        assertTrue(
                window.endDate()
                        .isBefore(LocalDate.of(2026, 12, 3)),
                "The window must not include the current day.");
    }

    @Test
    void shouldIncludeTheCurrentCalendarMonth() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        1,
                        LocalDate.of(2026, 12, 3));

        assertEquals(
                LocalDate.of(2026, 12, 1),
                window.startDate());

        assertEquals(
                LocalDate.of(2026, 12, 2),
                window.endDate());
    }

    @Test
    void shouldSpanTwelveMonthsForTheMaximumWindow() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        12,
                        LocalDate.of(2026, 12, 3));

        assertEquals(
                LocalDate.of(2026, 1, 1),
                window.startDate());

        assertEquals(
                LocalDate.of(2026, 12, 2),
                window.endDate());
    }

    @Test
    void shouldCrossTheYearBoundaryCorrectly() {

        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        3,
                        LocalDate.of(2026, 2, 15));

        assertEquals(
                LocalDate.of(2025, 12, 1),
                window.startDate());

        assertEquals(
                LocalDate.of(2026, 2, 14),
                window.endDate());
    }

    @Test
    void shouldProduceAnEmptyWindowOnTheFirstDayOfAMonth() {

        /*
         * On the first day of a month, the last completed day belongs
         * to the previous month, so the window ends before it starts.
         */
        HistoricalAnalysisWindow window =
                HistoricalAnalysisWindow.ofMonths(
                        1,
                        LocalDate.of(2026, 12, 1));

        assertEquals(
                LocalDate.of(2026, 12, 1),
                window.startDate());

        assertEquals(
                LocalDate.of(2026, 11, 30),
                window.endDate());
    }
}
