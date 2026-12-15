package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.dto.response.DishIntelligenceResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationComparisonResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationHistoryResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationMealOptionResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationStatisticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceCategoryStatusResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceOverviewResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceSuggestionResponse;
import com.smartmess.backend.entity.Dish;
import com.smartmess.backend.entity.MenuIntelligenceAnalysisRun;
import com.smartmess.backend.entity.MenuIntelligenceCombinationSuggestion;
import com.smartmess.backend.entity.MenuIntelligenceSuggestion;
import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.LicenseTier;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.enums.SuggestionPriority;
import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.DishRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.MenuIntelligenceAnalysisRunRepository;
import com.smartmess.backend.repository.MenuIntelligenceCombinationSuggestionRepository;
import com.smartmess.backend.repository.MenuIntelligenceSuggestionRepository;
import com.smartmess.backend.repository.projection.DishFeedbackAnalyticsProjection;
import com.smartmess.backend.repository.projection.DishRatingAnalyticsProjection;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.intelligence.AnalysisPeriod;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryExplanationResolver;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContextBuilder;
import com.smartmess.backend.service.intelligence.ProcessedFeedbackComment;
import com.smartmess.backend.service.intelligence.combination.CombinationDishSnapshotParser;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationAnalyticsService;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationComparisonCalculator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;
import com.smartmess.backend.service.intelligence.combination.MonthlyCombinationSummary;
import com.smartmess.backend.service.intelligence.combination.PerformanceClassification;

class MenuIntelligenceServiceImplTest {

    private DishFeedbackRatingRepository dishFeedbackRatingRepository;
    private MealFeedbackRepository mealFeedbackRepository;
    private DishRepository dishRepository;
    private CustomerSecurity customerSecurity;
    private MenuIntelligenceContextBuilder contextBuilder;
    private MenuIntelligenceAnalysisRunRepository analysisRunRepository;
    private MenuIntelligenceSuggestionRepository suggestionRepository;
    private MenuIntelligenceCombinationSuggestionRepository
            combinationSuggestionRepository;
    private MenuCombinationAnalyticsService analyticsService;
    private MenuCombinationComparisonCalculator comparisonCalculator;
    private CombinationDishSnapshotParser snapshotParser;
    private IntelligenceCategoryExplanationResolver explanationResolver;
    private AnalysisPeriodResolver periodResolver;
    private LicenseEntitlementResolver entitlementResolver;

    private MenuIntelligenceServiceImpl service;

    private final Long messId = 11L;

    /*
     * A fixed clock in the application time zone. The instant is
     * 2026-12-03T10:00:00+05:30, so the last completed day is
     * 2026-12-02.
     */
    private static final Clock FIXED_CLOCK =
            Clock.fixed(
                    Instant.parse("2026-12-03T04:30:00Z"),
                    ZoneId.of("Asia/Kolkata")
            );

    @BeforeEach
    void setUp() {
        dishFeedbackRatingRepository = mock(DishFeedbackRatingRepository.class);
        mealFeedbackRepository = mock(MealFeedbackRepository.class);
        dishRepository = mock(DishRepository.class);
        customerSecurity = mock(CustomerSecurity.class);
        contextBuilder = mock(MenuIntelligenceContextBuilder.class);
        analysisRunRepository = mock(MenuIntelligenceAnalysisRunRepository.class);
        suggestionRepository = mock(MenuIntelligenceSuggestionRepository.class);
        combinationSuggestionRepository =
                mock(MenuIntelligenceCombinationSuggestionRepository.class);
        analyticsService = mock(MenuCombinationAnalyticsService.class);
        comparisonCalculator = new MenuCombinationComparisonCalculator();
        snapshotParser = new CombinationDishSnapshotParser(
                new ObjectMapper());
        explanationResolver =
                new IntelligenceCategoryExplanationResolver();
        periodResolver = mock(AnalysisPeriodResolver.class);
        entitlementResolver = mock(LicenseEntitlementResolver.class);

        service = new MenuIntelligenceServiceImpl(
                dishFeedbackRatingRepository,
                mealFeedbackRepository,
                dishRepository,
                customerSecurity,
                contextBuilder,
                analysisRunRepository,
                suggestionRepository,
                combinationSuggestionRepository,
                analyticsService,
                comparisonCalculator,
                snapshotParser,
                explanationResolver,
                periodResolver,
                entitlementResolver,
                FIXED_CLOCK
        );

        when(customerSecurity.getCurrentMessId()).thenReturn(messId);

        /*
         * The entitlement of the default configuration grants
         * everything, so the licence does not change the behaviour
         * of the existing cases.
         */
        when(entitlementResolver.entitlementOf(messId))
                .thenReturn(new LicenseEntitlement(
                        LicenseTier.NONE,
                        LicenseEntitlement.UNLIMITED,
                        LicenseEntitlement.UNLIMITED,
                        true,
                        true
                ));
    }

    @Test
    void shouldReturnLatestAnalysisAndSuggestions() {
        LocalDate periodStart = LocalDate.of(2026, 10, 25);
        LocalDate periodEnd = LocalDate.of(2026, 10, 31);
        LocalDateTime completedAt = LocalDateTime.of(2026, 10, 31, 23, 5);

        MenuIntelligenceAnalysisRun analysisRun = new MenuIntelligenceAnalysisRun();
        analysisRun.setPeriodStart(periodStart);
        analysisRun.setPeriodEnd(periodEnd);
        analysisRun.setCompletedAt(completedAt);
        analysisRun.setSuggestionCount(2);

        Dish dish = new Dish();
        dish.setName("Paneer Masala");

        MenuIntelligenceSuggestion dishSuggestion =
                new MenuIntelligenceSuggestion();
        dishSuggestion.setDish(dish);
        dishSuggestion.setObservation("Customers frequently report excessive oil.");
        dishSuggestion.setRecommendation("Consider reducing the oil quantity.");
        dishSuggestion.setPriority(SuggestionPriority.HIGH);

        MenuIntelligenceSuggestion overallSuggestion =
                new MenuIntelligenceSuggestion();
        overallSuggestion.setDish(null);
        overallSuggestion.setObservation("Overall meal satisfaction is declining.");
        overallSuggestion.setRecommendation("Review meal quality and consistency.");
        overallSuggestion.setPriority(SuggestionPriority.MEDIUM);

        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                        messId, AnalysisRunStatus.SUCCESS))
                .thenReturn(Optional.of(analysisRun));

        when(suggestionRepository.findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of(dishSuggestion, overallSuggestion));

        MenuIntelligenceOverviewResponse response =
                service.getIntelligenceOverview();

        assertNotNull(response);
        assertNotNull(response.analysis());

        assertEquals(periodStart, response.analysis().periodStart());
        assertEquals(periodEnd, response.analysis().periodEnd());
        assertEquals(completedAt, response.analysis().completedAt());
        assertEquals(2, response.analysis().suggestionCount());

        assertEquals(2, response.suggestions().size());

        MenuIntelligenceSuggestionResponse first =
                response.suggestions().get(0);

        assertEquals("Paneer Masala", first.dishName());
        assertEquals(
                "Customers frequently report excessive oil.",
                first.observation()
        );
        assertEquals(
                "Consider reducing the oil quantity.",
                first.recommendation()
        );
        assertEquals(SuggestionPriority.HIGH, first.priority());

        MenuIntelligenceSuggestionResponse second =
                response.suggestions().get(1);

        assertNull(second.dishName());
        assertEquals(
                "Overall meal satisfaction is declining.",
                second.observation()
        );
        assertEquals(SuggestionPriority.MEDIUM, second.priority());

        verify(customerSecurity).getCurrentMessId();

        verify(analysisRunRepository)
                .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                        messId, AnalysisRunStatus.SUCCESS
                );

        verify(suggestionRepository).findLatestSuggestionsByMessId(messId);
    }

    @Test
    void shouldReturnEmptyOverviewWhenNoSuccessfulAnalysisExists() {
        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                        messId, AnalysisRunStatus.SUCCESS))
                .thenReturn(Optional.empty());

        MenuIntelligenceOverviewResponse response =
                service.getIntelligenceOverview();

        assertNotNull(response);
        assertNull(response.analysis());
        assertNotNull(response.suggestions());
        assertTrue(response.suggestions().isEmpty());

        verify(analysisRunRepository)
                .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                        messId, AnalysisRunStatus.SUCCESS
                );

        verify(suggestionRepository, never())
                .findLatestSuggestionsByMessId(anyLong());
    }

    @Test
    void shouldReturnAnalysisMetadataWhenNoSuggestionsExist() {
        MenuIntelligenceAnalysisRun analysisRun =
                new MenuIntelligenceAnalysisRun();

        analysisRun.setPeriodStart(LocalDate.of(2026, 10, 25));
        analysisRun.setPeriodEnd(LocalDate.of(2026, 10, 31));
        analysisRun.setCompletedAt(
                LocalDateTime.of(2026, 10, 31, 23, 5)
        );
        analysisRun.setSuggestionCount(0);

        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                        messId, AnalysisRunStatus.SUCCESS))
                .thenReturn(Optional.of(analysisRun));

        when(suggestionRepository.findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of());

        MenuIntelligenceOverviewResponse response =
                service.getIntelligenceOverview();

        assertNotNull(response);
        assertNotNull(response.analysis());
        assertEquals(0, response.analysis().suggestionCount());
        assertTrue(response.suggestions().isEmpty());

        verify(suggestionRepository).findLatestSuggestionsByMessId(messId);
    }

    @Test
    void shouldCombineDishRatingsCommentsAndAiSuggestionByDishId() {
        Dish paneer = new Dish();
        paneer.setDishId(101L);
        paneer.setName("Paneer Masala");
        paneer.setActive(true);

        Dish inactiveDish = new Dish();
        inactiveDish.setDishId(102L);
        inactiveDish.setName("Veg Kolhapuri");
        inactiveDish.setActive(false);

        DishRatingAnalyticsProjection rating =
                mock(DishRatingAnalyticsProjection.class);

        when(rating.getDishId()).thenReturn(101L);
        when(rating.getDishName()).thenReturn("Paneer Masala");
        when(rating.getTotalRatings()).thenReturn(10L);
        when(rating.getAverageRating()).thenReturn(4.2);
        when(rating.getOneStarCount()).thenReturn(0L);
        when(rating.getTwoStarCount()).thenReturn(1L);
        when(rating.getThreeStarCount()).thenReturn(1L);
        when(rating.getFourStarCount()).thenReturn(4L);
        when(rating.getFiveStarCount()).thenReturn(4L);

        DishFeedbackAnalyticsProjection feedback =
                mock(DishFeedbackAnalyticsProjection.class);

        when(feedback.getDishId()).thenReturn(101L);
        when(feedback.getDishName()).thenReturn("Paneer Masala");
        when(feedback.getTotalComments()).thenReturn(3L);

        MenuIntelligenceSuggestion aiSuggestion =
                new MenuIntelligenceSuggestion();

        aiSuggestion.setDish(paneer);
        aiSuggestion.setObservation("Customers report excessive oil.");
        aiSuggestion.setRecommendation("Reduce the oil quantity.");
        aiSuggestion.setPriority(SuggestionPriority.HIGH);

        when(dishRepository.findByMess_MessIdOrderByNameAsc(messId))
                .thenReturn(List.of(paneer, inactiveDish));

        when(dishFeedbackRatingRepository.getDishRatingAnalytics(messId))
                .thenReturn(List.of(rating));

        when(mealFeedbackRepository.getDishFeedbackAnalytics(messId))
                .thenReturn(List.of(feedback));

        when(suggestionRepository.findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of(aiSuggestion));

        List<DishIntelligenceResponse> response =
                service.getDishIntelligence();

        assertEquals(2, response.size());

        DishIntelligenceResponse paneerResponse = response.get(0);

        assertEquals(101L, paneerResponse.dishId());
        assertEquals("Paneer Masala", paneerResponse.dishName());
        assertTrue(paneerResponse.active());
        assertEquals(10L, paneerResponse.totalRatings());
        assertEquals(4.2, paneerResponse.averageRating());
        assertEquals(0L, paneerResponse.oneStarCount());
        assertEquals(1L, paneerResponse.twoStarCount());
        assertEquals(1L, paneerResponse.threeStarCount());
        assertEquals(4L, paneerResponse.fourStarCount());
        assertEquals(4L, paneerResponse.fiveStarCount());
        assertEquals(3L, paneerResponse.totalComments());

        assertNotNull(paneerResponse.aiSuggestion());
        assertEquals(
                "Customers report excessive oil.",
                paneerResponse.aiSuggestion().observation()
        );
        assertEquals(
                "Reduce the oil quantity.",
                paneerResponse.aiSuggestion().recommendation()
        );
        assertEquals(
                SuggestionPriority.HIGH,
                paneerResponse.aiSuggestion().priority()
        );

        DishIntelligenceResponse inactiveResponse = response.get(1);

        assertEquals(102L, inactiveResponse.dishId());
        assertEquals("Veg Kolhapuri", inactiveResponse.dishName());
        assertFalse(inactiveResponse.active());
        assertEquals(0L, inactiveResponse.totalRatings());
        assertNull(inactiveResponse.averageRating());
        assertEquals(0L, inactiveResponse.oneStarCount());
        assertEquals(0L, inactiveResponse.totalComments());
        assertNull(inactiveResponse.aiSuggestion());

        verify(customerSecurity, times(3)).getCurrentMessId();
        verify(dishRepository).findByMess_MessIdOrderByNameAsc(messId);
        verify(dishFeedbackRatingRepository).getDishRatingAnalytics(messId);
        verify(mealFeedbackRepository).getDishFeedbackAnalytics(messId);
        verify(suggestionRepository).findLatestSuggestionsByMessId(messId);
    }

    @Test
    void shouldReturnCombinationSuggestionsOfTheLatestSuccessfulRun() {

        MenuIntelligenceCombinationSuggestion suggestion =
                combinationSuggestion(
                        "LUNCH|12|34",
                        MealSession.LUNCH);

        when(combinationSuggestionRepository
                .findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of(suggestion));

        List<MenuCombinationSuggestionResponse> response =
                service.getCombinationSuggestions(null);

        assertEquals(1, response.size());

        MenuCombinationSuggestionResponse first = response.get(0);

        assertEquals("LUNCH|12|34", first.combinationSignature());
        assertEquals(MealSession.LUNCH, first.mealSession());
        assertEquals(12L, first.sabjiOneDishId());
        assertEquals("Aloo Gobi", first.sabjiOneDishName());
        assertEquals(34L, first.sabjiTwoDishId());
        assertEquals("Paneer Masala", first.sabjiTwoDishName());
        assertEquals(SuggestionPriority.HIGH, first.priority());

        /*
         * The raw snapshot is returned together with the parsed slot
         * roles.
         */
        assertNotNull(first.dishSnapshot());
        assertNotNull(first.originalSlots());
        assertEquals(
                34L,
                first.originalSlots().sabjiOne().dishId());
        assertEquals(
                "Paneer Masala",
                first.originalSlots().sabjiOne().dishName());

        verify(customerSecurity).getCurrentMessId();

        verify(combinationSuggestionRepository)
                .findLatestSuggestionsByMessId(messId);
    }

    @Test
    void shouldFilterCombinationSuggestionsByMealSession() {

        MenuIntelligenceCombinationSuggestion lunch =
                combinationSuggestion(
                        "LUNCH|12|34",
                        MealSession.LUNCH);

        MenuIntelligenceCombinationSuggestion dinner =
                combinationSuggestion(
                        "DINNER|12|34",
                        MealSession.DINNER);

        when(combinationSuggestionRepository
                .findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of(lunch, dinner));

        List<MenuCombinationSuggestionResponse> response =
                service.getCombinationSuggestions(MealSession.DINNER);

        assertEquals(1, response.size());
        assertEquals("DINNER|12|34", response.get(0).combinationSignature());
    }

    @Test
    void shouldReportLegacyRunWithNullCategoryStatusesAsNotEvaluated() {

        MenuIntelligenceAnalysisRun legacyRun =
                new MenuIntelligenceAnalysisRun();

        legacyRun.setStatus(AnalysisRunStatus.SUCCESS);
        legacyRun.setPeriodStart(LocalDate.of(2026, 11, 26));
        legacyRun.setPeriodEnd(LocalDate.of(2026, 12, 2));

        /*
         * A run created before the per-category statuses were
         * recorded keeps null values in the category columns.
         */
        assertNull(legacyRun.getDishIntelligenceStatus());
        assertNull(legacyRun.getOverallMealIntelligenceStatus());
        assertNull(legacyRun.getMenuCombinationIntelligenceStatus());

        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusInOrderByAnalysisRunIdDesc(
                        messId,
                        List.of(
                                AnalysisRunStatus.SUCCESS,
                                AnalysisRunStatus.INSUFFICIENT_DATA,
                                AnalysisRunStatus.FAILED)))
                .thenReturn(Optional.of(legacyRun));

        MenuIntelligenceCategoryStatusResponse response =
                service.getCategoryStatuses();

        assertNotNull(response);
        assertEquals(3, response.categories().size());

        for (MenuIntelligenceCategoryStatusResponse.CategoryStatus category
                : response.categories()) {

            assertEquals(
                    IntelligenceCategoryStatus.NOT_EVALUATED,
                    category.status());
            assertNull(category.skipReason());
            assertNotNull(category.explanation());
        }
    }

    @Test
    void shouldReportSkipReasonsAndExplanationsOfTheLatestRun() {

        MenuIntelligenceAnalysisRun run =
                new MenuIntelligenceAnalysisRun();

        run.setStatus(AnalysisRunStatus.INSUFFICIENT_DATA);
        run.setPeriodStart(LocalDate.of(2026, 11, 26));
        run.setPeriodEnd(LocalDate.of(2026, 12, 2));
        run.setDishIntelligenceStatus(
                IntelligenceCategoryStatus.ELIGIBLE);
        run.setOverallMealIntelligenceStatus(
                IntelligenceCategoryStatus.INELIGIBLE);
        run.setOverallMealIntelligenceSkipReason(
                "INSUFFICIENT_OVERALL_COMMENTS");
        run.setMenuCombinationIntelligenceStatus(
                IntelligenceCategoryStatus.INELIGIBLE);
        run.setMenuCombinationIntelligenceSkipReason(
                "NO_ELIGIBLE_COMBINATIONS");

        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusInOrderByAnalysisRunIdDesc(
                        messId,
                        List.of(
                                AnalysisRunStatus.SUCCESS,
                                AnalysisRunStatus.INSUFFICIENT_DATA,
                                AnalysisRunStatus.FAILED)))
                .thenReturn(Optional.of(run));

        MenuIntelligenceCategoryStatusResponse response =
                service.getCategoryStatuses();

        assertEquals(
                AnalysisRunStatus.INSUFFICIENT_DATA,
                response.runStatus());

        Map<IntelligenceCategory, MenuIntelligenceCategoryStatusResponse
                .CategoryStatus> byCategory =
                response.categories().stream()
                        .collect(Collectors.toMap(
                                MenuIntelligenceCategoryStatusResponse
                                        .CategoryStatus::category,
                                category -> category));

        MenuIntelligenceCategoryStatusResponse.CategoryStatus dish =
                byCategory.get(IntelligenceCategory.DISH);

        assertEquals(
                IntelligenceCategoryStatus.ELIGIBLE,
                dish.status());
        assertNull(dish.skipReason());

        MenuIntelligenceCategoryStatusResponse.CategoryStatus overall =
                byCategory.get(IntelligenceCategory.OVERALL_MEAL);

        assertEquals(
                IntelligenceCategoryStatus.INELIGIBLE,
                overall.status());
        assertEquals(
                "INSUFFICIENT_OVERALL_COMMENTS",
                overall.skipReason());
        assertNotNull(overall.explanation());

        MenuIntelligenceCategoryStatusResponse.CategoryStatus combination =
                byCategory.get(IntelligenceCategory.MENU_COMBINATION);

        assertEquals(
                IntelligenceCategoryStatus.INELIGIBLE,
                combination.status());
        assertEquals(
                "NO_ELIGIBLE_COMBINATIONS",
                combination.skipReason());
        assertNotNull(combination.explanation());
    }

    @Test
    void shouldReportNoCategoriesWhenNoRunHasReachedATerminalState() {

        when(analysisRunRepository
                .findFirstByMess_MessIdAndStatusInOrderByAnalysisRunIdDesc(
                        messId,
                        List.of(
                                AnalysisRunStatus.SUCCESS,
                                AnalysisRunStatus.INSUFFICIENT_DATA,
                                AnalysisRunStatus.FAILED)))
                .thenReturn(Optional.empty());

        MenuIntelligenceCategoryStatusResponse response =
                service.getCategoryStatuses();

        assertNotNull(response);
        assertNull(response.runStatus());
        assertEquals(3, response.categories().size());

        for (MenuIntelligenceCategoryStatusResponse.CategoryStatus category
                : response.categories()) {

            assertEquals(
                    IntelligenceCategoryStatus.NOT_EVALUATED,
                    category.status());
        }
    }

    @Test
    void shouldReturnCombinationStatisticsOfTheHistoricalWindow() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.8)));

        List<MenuCombinationStatisticsResponse> response =
                service.getCombinationStatistics(null, 6);

        assertEquals(1, response.size());

        MenuCombinationStatisticsResponse first = response.get(0);

        assertEquals("LUNCH|12|34", first.combinationSignature());
        assertEquals(4L, first.menuOccurrences());
        assertEquals(9L, first.feedbackSubmissions());
        assertEquals(6L, first.distinctCustomers());
        assertEquals(9L, first.derivedRatingCount());
        assertEquals(3.8, first.derivedAverageRating());

        /*
         * The distribution buckets are exhaustive, so their total is
         * the number of derived ratings.
         */
        assertEquals(
                first.derivedRatingCount(),
                first.oneStarCount()
                        + first.twoStarCount()
                        + first.threeStarCount()
                        + first.fourStarCount()
                        + first.fiveStarCount());
    }

    @Test
    void shouldExposeTheSupportingCommentsOfACombination() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.8)));

        List<MenuCombinationStatisticsResponse> response =
                service.getCombinationStatistics(null, 6);

        MenuCombinationStatisticsResponse first = response.get(0);

        /*
         * The overall meal comments and the comments about the two
         * primary Sabji dishes are reported separately, so the
         * attribution of each comment is never lost.
         */
        assertEquals(1, first.overallComments().size());

        assertEquals(
                "The meal felt light today.",
                first.overallComments().get(0).text());

        assertEquals(
                3L,
                first.overallComments().get(0).occurrences());

        assertEquals(1, first.pairDishComments().size());

        assertEquals(
                "Paneer was oily.",
                first.pairDishComments().get(0).text());

        assertEquals(
                2L,
                first.pairDishComments().get(0).occurrences());
    }

    @Test
    void shouldExposeTheMealOptionBreakdownAsSupportingContext() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.8)));

        List<MenuCombinationStatisticsResponse> response =
                service.getCombinationStatistics(null, 6);

        MenuCombinationStatisticsResponse first = response.get(0);

        assertEquals(2, first.mealOptionBreakdown().size());

        Map<MealOption, Long> submissionsByOption =
                first.mealOptionBreakdown()
                        .stream()
                        .collect(Collectors.toMap(
                                MenuCombinationMealOptionResponse
                                        ::mealOption,
                                option -> option.feedbackSubmissions()));

        assertEquals(4L, submissionsByOption.get(MealOption.FULL));
        assertEquals(5L, submissionsByOption.get(MealOption.HALF));

        /*
         * The difference keeps its existing nullable semantics.
         */
        assertEquals(0.3, first.mealOptionAverageDifference());
    }

    @Test
    void shouldExposeEmptyListsWhenACombinationHasNoSupportingContext() {

        MenuCombinationSummary summary = org.mockito.Mockito.mock(
                MenuCombinationSummary.class);

        when(summary.combinationKey()).thenReturn("LUNCH|12|34");
        when(summary.mealSession()).thenReturn(MealSession.LUNCH);
        when(summary.derivedRatingCount()).thenReturn(0L);

        /*
         * A combination without evidenced MealOption context has no
         * average difference.
         */
        when(summary.mealOptionBreakdown()).thenReturn(Map.of());
        when(summary.mealOptionAverageDifference()).thenReturn(null);
        when(summary.overallComments()).thenReturn(List.of());
        when(summary.pairDishComments()).thenReturn(List.of());

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(summary));

        List<MenuCombinationStatisticsResponse> response =
                service.getCombinationStatistics(null, 6);

        MenuCombinationStatisticsResponse first = response.get(0);

        /*
         * The supporting context is never null, so the client never
         * has to guard against a missing list.
         */
        assertNotNull(first.overallComments());
        assertTrue(first.overallComments().isEmpty());

        assertNotNull(first.pairDishComments());
        assertTrue(first.pairDishComments().isEmpty());

        assertNotNull(first.mealOptionBreakdown());
        assertTrue(first.mealOptionBreakdown().isEmpty());

        assertNull(first.mealOptionAverageDifference());
    }

    @Test
    void shouldExposeTheMonthlyRatingDistributionInTheHistory() {

        when(analyticsService.calculateHistory(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        new MonthlyCombinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                YearMonth.of(2026, 11),
                                3L,
                                7L,
                                7L,
                                3.9,
                                0L,
                                1L,
                                2L,
                                3L,
                                1L)));

        List<MenuCombinationHistoryResponse> response =
                service.getCombinationHistory(null, 6);

        MenuCombinationHistoryResponse first = response.get(0);

        assertEquals(0L, first.oneStarCount());
        assertEquals(1L, first.twoStarCount());
        assertEquals(2L, first.threeStarCount());
        assertEquals(3L, first.fourStarCount());
        assertEquals(1L, first.fiveStarCount());

        /*
         * The distribution buckets are exhaustive, so their total is
         * the number of derived ratings.
         */
        assertEquals(
                first.derivedRatingCount(),
                first.oneStarCount()
                        + first.twoStarCount()
                        + first.threeStarCount()
                        + first.fourStarCount()
                        + first.fiveStarCount());
    }

    @Test
    void shouldResolveTheHistoricalWindowIndependentlyOfTheAnalysisPeriod() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of());

        service.getCombinationStatistics(null, 6);

        /*
         * The window starts on the first day of the earliest month
         * and ends on the last completed day. The saved AI analysis
         * period is never consulted.
         */
        verify(analyticsService).calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2));

        verify(periodResolver, never()).resolve(any(), any());
    }

    @Test
    void shouldUseTheDefaultHistoricalWindowWhenNoMonthsAreRequested() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of());

        service.getCombinationStatistics(null, null);

        verify(analyticsService).calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2));
    }

    @Test
    void shouldCapTheHistoricalWindowAtTheMaximumNumberOfMonths() {

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of());

        service.getCombinationStatistics(null, 500);

        verify(analyticsService).calculateStatistics(
                messId,
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2026, 12, 2));
    }

    @Test
    void shouldReturnMonthlyHistoryBuckets() {

        when(analyticsService.calculateHistory(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        new MonthlyCombinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                YearMonth.of(2026, 11),
                                3L,
                                7L,
                                7L,
                                3.9,
                                0L,
                                1L,
                                2L,
                                3L,
                                1L),
                        new MonthlyCombinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                YearMonth.of(2026, 12),
                                2L,
                                4L,
                                4L,
                                3.5,
                                0L,
                                1L,
                                2L,
                                3L,
                                1L)));

        List<MenuCombinationHistoryResponse> response =
                service.getCombinationHistory(null, 6);

        assertEquals(2, response.size());
        assertEquals("2026-11", response.get(0).month());
        assertEquals(3L, response.get(0).menuOccurrences());
        assertEquals(7L, response.get(0).feedbackSubmissions());
        assertEquals(3.9, response.get(0).derivedAverageRating());
        assertEquals("2026-12", response.get(1).month());
    }

    @Test
    void shouldReturnOnlyTheMonthsThatContainData() {

        when(analyticsService.calculateHistory(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        new MonthlyCombinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                YearMonth.of(2026, 11),
                                3L,
                                7L,
                                7L,
                                3.9,
                                0L,
                                1L,
                                2L,
                                3L,
                                1L)));

        List<MenuCombinationHistoryResponse> response =
                service.getCombinationHistory(null, 6);

        /*
         * A month without data is omitted rather than reported with a
         * zero value.
         */
        assertEquals(1, response.size());
        assertEquals("2026-11", response.get(0).month());
    }

    @Test
    void shouldCompareTheCurrentAndPreviousAnalysisWindows() {

        when(periodResolver.resolve(messId, null))
                .thenReturn(new AnalysisPeriod(
                        7,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                4.2)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 19),
                LocalDate.of(2026, 11, 25)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.5)));

        List<MenuCombinationComparisonResponse> response =
                service.getCombinationComparison(null);

        assertEquals(1, response.size());

        MenuCombinationComparisonResponse first = response.get(0);

        assertEquals("LUNCH|12|34", first.combinationSignature());
        assertEquals(4.2, first.currentPeriod().derivedAverageRating());
        assertEquals(3.5, first.previousPeriod().derivedAverageRating());
        assertEquals("IMPROVED", first.trend());
    }

    @Test
    void shouldReportInsufficientDataWhenEitherWindowHasNoDerivedRatings() {

        when(periodResolver.resolve(messId, null))
                .thenReturn(new AnalysisPeriod(
                        7,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                4.2)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 19),
                LocalDate.of(2026, 11, 25)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                0L,
                                null)));

        List<MenuCombinationComparisonResponse> response =
                service.getCombinationComparison(null);

        assertEquals(1, response.size());
        assertEquals("INSUFFICIENT_DATA", response.get(0).trend());
    }

    @Test
    void shouldIncludeCombinationsThatOnlyAppearInThePreviousWindow() {

        when(periodResolver.resolve(messId, null))
                .thenReturn(new AnalysisPeriod(
                        7,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of());

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 19),
                LocalDate.of(2026, 11, 25)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.5)));

        List<MenuCombinationComparisonResponse> response =
                service.getCombinationComparison(null);

        assertEquals(1, response.size());
        assertNull(response.get(0).currentPeriod());
        assertNotNull(response.get(0).previousPeriod());
        assertEquals("INSUFFICIENT_DATA", response.get(0).trend());
    }

    @Test
    void shouldNeverMergeLunchAndDinnerInTheComparison() {

        when(periodResolver.resolve(messId, null))
                .thenReturn(new AnalysisPeriod(
                        7,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 11, 19),
                        LocalDate.of(2026, 11, 25)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 2)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                4.2),
                        combinationSummary(
                                "DINNER|12|34",
                                MealSession.DINNER,
                                9L,
                                3.0)));

        when(analyticsService.calculateStatistics(
                messId,
                LocalDate.of(2026, 11, 19),
                LocalDate.of(2026, 11, 25)))
                .thenReturn(List.of(
                        combinationSummary(
                                "LUNCH|12|34",
                                MealSession.LUNCH,
                                9L,
                                3.5),
                        combinationSummary(
                                "DINNER|12|34",
                                MealSession.DINNER,
                                9L,
                                3.0)));

        List<MenuCombinationComparisonResponse> response =
                service.getCombinationComparison(null);

        assertEquals(2, response.size());
        assertEquals(
                MealSession.LUNCH,
                response.get(0).mealSession());
        assertEquals(
                MealSession.DINNER,
                response.get(1).mealSession());
    }

    @Test
    void shouldAlwaysScopeEveryCombinationQueryToTheAuthenticatedMess() {

        when(combinationSuggestionRepository
                .findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of());

        when(analyticsService.calculateStatistics(
                anyLong(), any(), any()))
                .thenReturn(List.of());

        when(analyticsService.calculateHistory(
                anyLong(), any(), any()))
                .thenReturn(List.of());

        service.getCombinationSuggestions(null);
        service.getCombinationStatistics(null, 6);
        service.getCombinationHistory(null, 6);

        verify(combinationSuggestionRepository)
                .findLatestSuggestionsByMessId(messId);

        verify(analyticsService).calculateStatistics(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2));

        verify(analyticsService).calculateHistory(
                messId,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 12, 2));
    }

    private MenuIntelligenceCombinationSuggestion
            combinationSuggestion(
            String signature,
            MealSession mealSession) {

        MenuIntelligenceCombinationSuggestion suggestion =
                new MenuIntelligenceCombinationSuggestion();

        suggestion.setCombinationSignature(signature);
        suggestion.setMealSession(mealSession);
        suggestion.setSabjiOneDishId(12L);
        suggestion.setSabjiOneDishName("Aloo Gobi");
        suggestion.setSabjiTwoDishId(34L);
        suggestion.setSabjiTwoDishName("Paneer Masala");
        suggestion.setObservation("The combination performs consistently.");
        suggestion.setRecommendation("Keep this combination in rotation.");
        suggestion.setPriority(SuggestionPriority.HIGH);
        suggestion.setPeriodStart(LocalDate.of(2026, 11, 26));
        suggestion.setPeriodEnd(LocalDate.of(2026, 12, 2));

        /*
         * The canonical pair is in sorted order, while the original
         * slot roles are in the observed order.
         */
        suggestion.setDishSnapshot("""
                {
                  "combinationKey": "LUNCH|12|34",
                  "mealSession": "LUNCH",
                  "canonicalPair": [
                    {"dishId": 12, "dishName": "Aloo Gobi"},
                    {"dishId": 34, "dishName": "Paneer Masala"}
                  ],
                  "originalSlots": {
                    "SABJI_ONE": {"dishId": 34, "dishName": "Paneer Masala"},
                    "SABJI_TWO": {"dishId": 12, "dishName": "Aloo Gobi"}
                  }
                }
                """);

        return suggestion;
    }

    private MenuCombinationSummary combinationSummary(
            String signature,
            MealSession mealSession,
            long derivedRatingCount,
            Double derivedAverageRating) {

        return new MenuCombinationSummary(
                signature,
                mealSession,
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
                derivedRatingCount - 6,
                derivedRatingCount < 2 ? null : 0.82,
                derivedRatingCount < 2
                        ? null
                        : PerformanceClassification.CONSISTENTLY_POPULAR,
                Map.of(
                        MealOption.FULL, 4L,
                        MealOption.HALF, 5L),
                0.3,
                List.of(),
                List.of(
                        new ProcessedFeedbackComment(
                                "The meal felt light today.",
                                3L)),
                List.of(
                        new ProcessedFeedbackComment(
                                "Paneer was oily.",
                                2L))
        );
    }

    @Test
    void shouldReturnEmptyDishIntelligenceWhenMessHasNoDishes() {
        when(dishRepository.findByMess_MessIdOrderByNameAsc(messId))
                .thenReturn(List.of());

        when(dishFeedbackRatingRepository.getDishRatingAnalytics(messId))
                .thenReturn(List.of());

        when(mealFeedbackRepository.getDishFeedbackAnalytics(messId))
                .thenReturn(List.of());

        when(suggestionRepository.findLatestSuggestionsByMessId(messId))
                .thenReturn(List.of());

        List<DishIntelligenceResponse> response =
                service.getDishIntelligence();

        assertNotNull(response);
        assertTrue(response.isEmpty());

        verify(dishRepository).findByMess_MessIdOrderByNameAsc(messId);
    }
}
