package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;

class MenuCombinationComparisonCalculatorTest {

    private MenuCombinationComparisonCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new MenuCombinationComparisonCalculator();
    }

    @Test
    void shouldReportAnImprovedTrend() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 4.2)),
                List.of(summary("LUNCH|12|34", 9L, 3.5)));

        assertEquals(1, result.size());
        assertEquals("IMPROVED", result.get(0).trend());
    }

    @Test
    void shouldReportADeclinedTrend() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 3.5)),
                List.of(summary("LUNCH|12|34", 9L, 4.2)));

        assertEquals(1, result.size());
        assertEquals("DECLINED", result.get(0).trend());
    }

    @Test
    void shouldReportAStableTrendWithinTheThreshold() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 3.6)),
                List.of(summary("LUNCH|12|34", 9L, 3.5)));

        assertEquals(1, result.size());
        assertEquals("STABLE", result.get(0).trend());
    }

    @Test
    void shouldReportInsufficientDataWhenTheCurrentWindowHasNoRatings() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 0L, null)),
                List.of(summary("LUNCH|12|34", 9L, 3.5)));

        assertEquals(1, result.size());
        assertEquals("INSUFFICIENT_DATA", result.get(0).trend());
    }

    @Test
    void shouldReportInsufficientDataWhenThePreviousWindowHasNoRatings() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 4.2)),
                List.of(summary("LUNCH|12|34", 0L, null)));

        assertEquals(1, result.size());
        assertEquals("INSUFFICIENT_DATA", result.get(0).trend());
    }

    @Test
    void shouldReportInsufficientDataWhenACombinationIsMissingFromAWindow() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 4.2)),
                List.of());

        assertEquals(1, result.size());
        assertEquals("INSUFFICIENT_DATA", result.get(0).trend());
        assertNull(result.get(0).previous());
    }

    @Test
    void shouldConsiderTheUnionOfBothWindows() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 4.2)),
                List.of(summary("DINNER|12|34", 9L, 3.5)));

        assertEquals(2, result.size());
        assertEquals("LUNCH|12|34", result.get(0).combinationKey());
        assertEquals("DINNER|12|34", result.get(1).combinationKey());
    }

    @Test
    void shouldNeverMergeLunchAndDinnerIntoOneResult() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(
                        summary("LUNCH|12|34", 9L, 4.2),
                        summary("DINNER|12|34", 9L, 3.0)),
                List.of(
                        summary("LUNCH|12|34", 9L, 3.5),
                        summary("DINNER|12|34", 9L, 3.0)));

        assertEquals(2, result.size());

        assertEquals(
                MealSession.LUNCH,
                result.get(0).mealSession());

        assertEquals(
                MealSession.DINNER,
                result.get(1).mealSession());
    }

    @Test
    void shouldReportTheWindowStatisticsOfBothSides() {

        List<MenuCombinationComparison> result = calculator.compare(
                List.of(summary("LUNCH|12|34", 9L, 4.2)),
                List.of(summary("LUNCH|12|34", 6L, 3.5)));

        assertEquals(9L, result.get(0).current().derivedRatingCount());
        assertEquals(4.2, result.get(0).current().derivedAverageRating());
        assertEquals(6L, result.get(0).previous().derivedRatingCount());
        assertEquals(3.5, result.get(0).previous().derivedAverageRating());
    }

    @Test
    void shouldReturnAnEmptyResultWhenBothWindowsAreEmpty() {

        List<MenuCombinationComparison> result =
                calculator.compare(List.of(), List.of());

        assertEquals(0, result.size());
    }

    private MenuCombinationSummary summary(
            String combinationKey,
            long derivedRatingCount,
            Double derivedAverageRating) {

        return new MenuCombinationSummary(
                combinationKey,
                combinationKey.startsWith("LUNCH")
                        ? MealSession.LUNCH
                        : MealSession.DINNER,
                12L,
                "Aloo Gobi",
                34L,
                "Paneer Masala",
                4L,
                9L,
                6L,
                derivedRatingCount,
                derivedAverageRating,
                0L,
                1L,
                2L,
                3L,
                derivedRatingCount > 6 ? derivedRatingCount - 6 : 0L,
                derivedRatingCount < 2 ? null : 0.82,
                derivedRatingCount < 2
                        ? null
                        : PerformanceClassification.CONSISTENTLY_POPULAR,
                Map.of(MealOption.FULL, 9L),
                null,
                List.of(),
                List.of(),
                List.of()
        );
    }
}
