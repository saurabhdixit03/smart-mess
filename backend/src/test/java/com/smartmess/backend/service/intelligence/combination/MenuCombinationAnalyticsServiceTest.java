package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.projection.CombinationObservationProjection;

@ExtendWith(MockitoExtension.class)
class MenuCombinationAnalyticsServiceTest {

    @Mock
    private DishFeedbackRatingRepository dishFeedbackRatingRepository;

    @Mock
    private MealFeedbackRepository mealFeedbackRepository;

    @Mock
    private MenuCombinationCalculator menuCombinationCalculator;

    private MenuCombinationAnalyticsService service;

    private static final Long MESS_ID = 1L;

    private static final LocalDate START = LocalDate.of(2026, 7, 1);

    private static final LocalDate END = LocalDate.of(2026, 12, 2);

    @BeforeEach
    void setUp() {
        service = new MenuCombinationAnalyticsService(
                dishFeedbackRatingRepository,
                mealFeedbackRepository,
                menuCombinationCalculator
        );
    }

    @Test
    void shouldScopeTheObservationQueryToTheMessAndTheWindow() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of());

        when(mealFeedbackRepository.getCombinationComments(
                MESS_ID, START, END))
                .thenReturn(List.of());

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of());

        service.calculateStatistics(MESS_ID, START, END);

        verify(dishFeedbackRatingRepository).getCombinationObservations(
                MESS_ID, START, END);

        verify(mealFeedbackRepository).getCombinationComments(
                MESS_ID, START, END);
    }

    @Test
    void shouldReuseTheCalculatorForTheStatistics() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(observation()));

        when(mealFeedbackRepository.getCombinationComments(
                MESS_ID, START, END))
                .thenReturn(List.of());

        MenuCombinationSummary summary = org.mockito.Mockito.mock(
                MenuCombinationSummary.class);

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(summary));

        List<MenuCombinationSummary> result =
                service.calculateStatistics(MESS_ID, START, END);

        assertEquals(1, result.size());

        /*
         * The calculator is the single source of the analytical
         * semantics, so the distinct counts and the derived ratings
         * can never diverge from the AI context.
         */
        verify(menuCombinationCalculator, org.mockito.Mockito.times(1))
                .calculate(
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void shouldGroupTheHistoryByCalendarMonth() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(
                        observation(LocalDate.of(2026, 11, 5)),
                        observation(LocalDate.of(2026, 11, 20)),
                        observation(LocalDate.of(2026, 12, 1))));

        /*
         * The calculator is called once per month that contains data,
         * and each call produces one bucket per combination.
         */
        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(
                        org.mockito.Mockito.mock(MenuCombinationSummary.class)));

        List<MonthlyCombinationSummary> result =
                service.calculateHistory(MESS_ID, START, END);

        /*
         * Two months contain data, so two buckets are produced. The
         * months without data are never reported.
         */
        assertEquals(2, result.size());

        assertEquals(
                java.time.YearMonth.of(2026, 11),
                result.get(0).month());

        assertEquals(
                java.time.YearMonth.of(2026, 12),
                result.get(1).month());

        verify(menuCombinationCalculator, org.mockito.Mockito.times(2))
                .calculate(
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void shouldNotProduceAHistoryBucketForAMonthWithoutData() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(
                        observation(LocalDate.of(2026, 11, 5))));

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(
                        org.mockito.Mockito.mock(MenuCombinationSummary.class)));

        List<MonthlyCombinationSummary> result =
                service.calculateHistory(MESS_ID, START, END);

        assertEquals(1, result.size());
        assertEquals(
                java.time.YearMonth.of(2026, 11),
                result.get(0).month());
    }

    @Test
    void shouldReturnNoHistoryBucketsWhenThereIsNoData() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of());

        List<MonthlyCombinationSummary> result =
                service.calculateHistory(MESS_ID, START, END);

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldIgnoreObservationsWithoutAMenuDateInTheHistory() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(observation(null)));

        List<MonthlyCombinationSummary> result =
                service.calculateHistory(MESS_ID, START, END);

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldNotReadCommentsForTheHistoryBuckets() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(observation()));

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(
                        org.mockito.Mockito.mock(MenuCombinationSummary.class)));

        service.calculateHistory(MESS_ID, START, END);

        verify(mealFeedbackRepository, org.mockito.Mockito.never())
                .getCombinationComments(
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldCarryTheRatingDistributionIntoTheHistoryBuckets() {

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID, START, END))
                .thenReturn(List.of(observation()));

        MenuCombinationSummary summary = org.mockito.Mockito.mock(
                MenuCombinationSummary.class);

        when(summary.combinationKey()).thenReturn("LUNCH|12|34");
        when(summary.mealSession()).thenReturn(MealSession.LUNCH);
        when(summary.menuOccurrences()).thenReturn(2L);
        when(summary.feedbackSubmissions()).thenReturn(5L);
        when(summary.derivedRatingCount()).thenReturn(5L);
        when(summary.derivedAverageRating()).thenReturn(3.6);
        when(summary.oneStarCount()).thenReturn(0L);
        when(summary.twoStarCount()).thenReturn(1L);
        when(summary.threeStarCount()).thenReturn(1L);
        when(summary.fourStarCount()).thenReturn(2L);
        when(summary.fiveStarCount()).thenReturn(1L);

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(summary));

        List<MonthlyCombinationSummary> result =
                service.calculateHistory(MESS_ID, START, END);

        assertEquals(1, result.size());

        MonthlyCombinationSummary bucket = result.get(0);

        assertEquals(0L, bucket.oneStarCount());
        assertEquals(1L, bucket.twoStarCount());
        assertEquals(1L, bucket.threeStarCount());
        assertEquals(2L, bucket.fourStarCount());
        assertEquals(1L, bucket.fiveStarCount());

        /*
         * The distribution buckets are exhaustive, so their total is
         * the number of derived ratings.
         */
        assertEquals(
                bucket.derivedRatingCount(),
                bucket.oneStarCount()
                        + bucket.twoStarCount()
                        + bucket.threeStarCount()
                        + bucket.fourStarCount()
                        + bucket.fiveStarCount());
    }

    private CombinationObservationProjection observation() {
        return observation(LocalDate.of(2026, 11, 5));
    }

    private CombinationObservationProjection observation(
            LocalDate menuDate) {

        return new CombinationObservationProjection() {

            @Override
            public Long getMealFeedbackId() {
                return 500L;
            }

            @Override
            public Long getMenuId() {
                return 700L;
            }

            @Override
            public LocalDate getMenuDate() {
                return menuDate;
            }

            @Override
            public MealSession getMealSession() {
                return MealSession.LUNCH;
            }

            @Override
            public Long getCustomerId() {
                return 900L;
            }

            @Override
            public MealOption getMealOption() {
                return MealOption.FULL;
            }

            @Override
            public Long getDishId() {
                return 12L;
            }

            @Override
            public String getDishName() {
                return "Aloo Gobi";
            }

            @Override
            public Integer getRating() {
                return 4;
            }

            @Override
            public Long getSabjiOneDishId() {
                return 12L;
            }

            @Override
            public String getSabjiOneDishName() {
                return "Aloo Gobi";
            }

            @Override
            public Long getSabjiTwoDishId() {
                return 34L;
            }

            @Override
            public String getSabjiTwoDishName() {
                return "Paneer Masala";
            }

            @Override
            public Long getDalDishId() {
                return 50L;
            }

            @Override
            public String getDalDishName() {
                return "Dal Fry";
            }

            @Override
            public Long getRiceDishId() {
                return 60L;
            }

            @Override
            public String getRiceDishName() {
                return "Jeera Rice";
            }

            @Override
            public Long getSweetDishId() {
                return null;
            }

            @Override
            public String getSweetDishName() {
                return null;
            }
        };
    }
}
