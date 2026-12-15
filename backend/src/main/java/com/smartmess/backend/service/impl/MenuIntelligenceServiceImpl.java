package com.smartmess.backend.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.dto.response.DishFeedbackAnalyticsResponse;
import com.smartmess.backend.dto.response.DishIntelligenceResponse;
import com.smartmess.backend.dto.response.DishRatingAnalyticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationCommentResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationComparisonResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationHistoryResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationMealOptionResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationStatisticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSupportingVariationResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceAnalysisResponse;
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
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.DishRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.MenuIntelligenceAnalysisRunRepository;
import com.smartmess.backend.repository.MenuIntelligenceCombinationSuggestionRepository;
import com.smartmess.backend.repository.MenuIntelligenceSuggestionRepository;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.LicenseEntitlement;
import com.smartmess.backend.service.LicenseEntitlementResolver;
import com.smartmess.backend.service.MenuIntelligenceService;
import com.smartmess.backend.service.intelligence.AnalysisPeriod;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryExplanationResolver;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContextBuilder;
import com.smartmess.backend.service.intelligence.ProcessedFeedbackComment;
import com.smartmess.backend.service.intelligence.combination.CombinationDishSnapshotParser;
import com.smartmess.backend.service.intelligence.combination.HistoricalAnalysisWindow;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationAnalyticsService;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationComparison;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationComparisonCalculator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;
import com.smartmess.backend.service.intelligence.combination.MonthlyCombinationSummary;

@Service
public class MenuIntelligenceServiceImpl
        implements MenuIntelligenceService {

    /**
     * The default number of calendar months included in the
     * historical statistics.
     */
    public static final int DEFAULT_HISTORY_MONTHS = 6;

    /**
     * The maximum number of calendar months included in the
     * historical statistics.
     */
    public static final int MAX_HISTORY_MONTHS = 24;

    /**
     * The run statuses that count as a finished analysis.
     */
    private static final List<AnalysisRunStatus> TERMINAL_RUN_STATUSES =
            List.of(
                    AnalysisRunStatus.SUCCESS,
                    AnalysisRunStatus.INSUFFICIENT_DATA,
                    AnalysisRunStatus.FAILED
            );

    private final DishFeedbackRatingRepository dishFeedbackRatingRepository;
    private final MealFeedbackRepository mealFeedbackRepository;
    private final DishRepository dishRepository;
    private final CustomerSecurity customerSecurity;
    private final MenuIntelligenceContextBuilder contextBuilder;
    private final MenuIntelligenceAnalysisRunRepository analysisRunRepository;
    private final MenuIntelligenceSuggestionRepository suggestionRepository;
    private final MenuIntelligenceCombinationSuggestionRepository
            combinationSuggestionRepository;
    private final MenuCombinationAnalyticsService analyticsService;
    private final MenuCombinationComparisonCalculator comparisonCalculator;
    private final CombinationDishSnapshotParser snapshotParser;
    private final IntelligenceCategoryExplanationResolver
            explanationResolver;
    private final AnalysisPeriodResolver periodResolver;
    private final LicenseEntitlementResolver entitlementResolver;
    private final Clock clock;

    public MenuIntelligenceServiceImpl(
            DishFeedbackRatingRepository dishFeedbackRatingRepository,
            MealFeedbackRepository mealFeedbackRepository,
            DishRepository dishRepository,
            CustomerSecurity customerSecurity,
            MenuIntelligenceContextBuilder contextBuilder,
            MenuIntelligenceAnalysisRunRepository analysisRunRepository,
            MenuIntelligenceSuggestionRepository suggestionRepository,
            MenuIntelligenceCombinationSuggestionRepository
                    combinationSuggestionRepository,
            MenuCombinationAnalyticsService analyticsService,
            MenuCombinationComparisonCalculator comparisonCalculator,
            CombinationDishSnapshotParser snapshotParser,
            IntelligenceCategoryExplanationResolver explanationResolver,
            AnalysisPeriodResolver periodResolver,
            LicenseEntitlementResolver entitlementResolver,
            Clock clock) {

        this.dishFeedbackRatingRepository = dishFeedbackRatingRepository;
        this.mealFeedbackRepository = mealFeedbackRepository;
        this.dishRepository = dishRepository;
        this.customerSecurity = customerSecurity;
        this.contextBuilder = contextBuilder;
        this.analysisRunRepository = analysisRunRepository;
        this.suggestionRepository = suggestionRepository;
        this.combinationSuggestionRepository =
                combinationSuggestionRepository;
        this.analyticsService = analyticsService;
        this.comparisonCalculator = comparisonCalculator;
        this.snapshotParser = snapshotParser;
        this.explanationResolver = explanationResolver;
        this.periodResolver = periodResolver;
        this.entitlementResolver = entitlementResolver;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DishRatingAnalyticsResponse> getDishRatingAnalytics() {
        Long messId = customerSecurity.getCurrentMessId();

        return dishFeedbackRatingRepository.getDishRatingAnalytics(messId)
                .stream()
                .map(projection -> new DishRatingAnalyticsResponse(
                        projection.getDishId(),
                        projection.getDishName(),
                        projection.getTotalRatings(),
                        projection.getAverageRating(),
                        projection.getOneStarCount(),
                        projection.getTwoStarCount(),
                        projection.getThreeStarCount(),
                        projection.getFourStarCount(),
                        projection.getFiveStarCount()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DishFeedbackAnalyticsResponse> getDishFeedbackAnalytics() {
        Long messId = customerSecurity.getCurrentMessId();

        return mealFeedbackRepository.getDishFeedbackAnalytics(messId)
                .stream()
                .map(projection -> new DishFeedbackAnalyticsResponse(
                        projection.getDishId(),
                        projection.getDishName(),
                        projection.getTotalComments()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DishIntelligenceResponse> getDishIntelligence() {
        Long messId = customerSecurity.getCurrentMessId();

        Map<Long, DishRatingAnalyticsResponse> ratingsByDishId =
                new HashMap<>();

        getDishRatingAnalytics().forEach(rating ->
                ratingsByDishId.put(rating.dishId(), rating));

        Map<Long, DishFeedbackAnalyticsResponse> feedbackByDishId =
                new HashMap<>();

        getDishFeedbackAnalytics().forEach(feedback ->
                feedbackByDishId.put(feedback.dishId(), feedback));

        Map<Long, DishIntelligenceResponse.AiSuggestion> suggestionsByDishId =
                new HashMap<>();

        suggestionRepository.findLatestSuggestionsByMessId(messId)
                .forEach(suggestion -> {
                    if (suggestion.getDish() != null) {
                        Long dishId = suggestion.getDish().getDishId();

                        suggestionsByDishId.putIfAbsent(
                                dishId,
                                mapToAiSuggestion(suggestion));
                    }
                });

        return dishRepository.findByMess_MessIdOrderByNameAsc(messId)
                .stream()
                .map(dish -> mapToDishIntelligence(
                        dish,
                        ratingsByDishId.get(dish.getDishId()),
                        feedbackByDishId.get(dish.getDishId()),
                        suggestionsByDishId.get(dish.getDishId())))
                .toList();
    }

    private DishIntelligenceResponse mapToDishIntelligence(
            Dish dish,
            DishRatingAnalyticsResponse rating,
            DishFeedbackAnalyticsResponse feedback,
            DishIntelligenceResponse.AiSuggestion aiSuggestion) {

        return new DishIntelligenceResponse(
                dish.getDishId(),
                dish.getName(),
                dish.isActive(),
                rating == null ? 0L : rating.totalRatings(),
                rating == null ? null : rating.averageRating(),
                rating == null ? 0L : rating.oneStarCount(),
                rating == null ? 0L : rating.twoStarCount(),
                rating == null ? 0L : rating.threeStarCount(),
                rating == null ? 0L : rating.fourStarCount(),
                rating == null ? 0L : rating.fiveStarCount(),
                feedback == null ? 0L : feedback.totalComments(),
                aiSuggestion);
    }

    private DishIntelligenceResponse.AiSuggestion mapToAiSuggestion(
            MenuIntelligenceSuggestion suggestion) {

        return new DishIntelligenceResponse.AiSuggestion(
                suggestion.getObservation(),
                suggestion.getRecommendation(),
                suggestion.getPriority());
    }

    @Override
    @Transactional(readOnly = true)
    public MenuIntelligenceContext buildIntelligenceContext() {
        Long messId = customerSecurity.getCurrentMessId();
        return contextBuilder.build(messId);
    }

    @Override
    @Transactional(readOnly = true)
    public MenuIntelligenceOverviewResponse getIntelligenceOverview() {
        Long messId = customerSecurity.getCurrentMessId();

        MenuIntelligenceAnalysisRun latestSuccessfulRun =
                analysisRunRepository
                        .findFirstByMess_MessIdAndStatusOrderByAnalysisRunIdDesc(
                                messId,
                                AnalysisRunStatus.SUCCESS)
                        .orElse(null);

        if (latestSuccessfulRun == null) {
            return new MenuIntelligenceOverviewResponse(null, List.of());
        }

        MenuIntelligenceAnalysisResponse analysisResponse =
                new MenuIntelligenceAnalysisResponse(
                        latestSuccessfulRun.getPeriodStart(),
                        latestSuccessfulRun.getPeriodEnd(),
                        latestSuccessfulRun.getCompletedAt(),
                        latestSuccessfulRun.getSuggestionCount());

        List<MenuIntelligenceSuggestionResponse> suggestions =
                suggestionRepository.findLatestSuggestionsByMessId(messId)
                        .stream()
                        .map(this::mapToSuggestionResponse)
                        .toList();

        return new MenuIntelligenceOverviewResponse(
                analysisResponse,
                suggestions);
    }

    private MenuIntelligenceSuggestionResponse mapToSuggestionResponse(
            MenuIntelligenceSuggestion suggestion) {

        String dishName = suggestion.getDish() == null
                ? null
                : suggestion.getDish().getName();

        return new MenuIntelligenceSuggestionResponse(
                dishName,
                suggestion.getObservation(),
                suggestion.getRecommendation(),
                suggestion.getPriority());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MenuCombinationSuggestionResponse>
            getCombinationSuggestions(MealSession mealSession) {

        Long messId = customerSecurity.getCurrentMessId();

        return combinationSuggestionRepository
                .findLatestSuggestionsByMessId(messId)
                .stream()
                .filter(suggestion -> matchesSession(
                        suggestion.getMealSession(),
                        mealSession))
                .map(this::mapToCombinationSuggestionResponse)
                .toList();
    }

    private MenuCombinationSuggestionResponse
            mapToCombinationSuggestionResponse(
            MenuIntelligenceCombinationSuggestion suggestion) {

        return new MenuCombinationSuggestionResponse(
                suggestion.getCombinationSignature(),
                suggestion.getMealSession(),
                suggestion.getSabjiOneDishId(),
                suggestion.getSabjiOneDishName(),
                suggestion.getSabjiTwoDishId(),
                suggestion.getSabjiTwoDishName(),
                snapshotParser.parseOriginalSlots(
                        suggestion.getDishSnapshot()),
                suggestion.getObservation(),
                suggestion.getRecommendation(),
                suggestion.getPriority(),
                suggestion.getPeriodStart(),
                suggestion.getPeriodEnd(),
                suggestion.getDishSnapshot()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public MenuIntelligenceCategoryStatusResponse getCategoryStatuses() {

        Long messId = customerSecurity.getCurrentMessId();

        MenuIntelligenceAnalysisRun latestRun =
                analysisRunRepository
                        .findFirstByMess_MessIdAndStatusInOrderByAnalysisRunIdDesc(
                                messId,
                                TERMINAL_RUN_STATUSES)
                        .orElse(null);

        if (latestRun == null) {

            /*
             * No analysis has ever reached a terminal state, so no
             * category was evaluated.
             */
            return new MenuIntelligenceCategoryStatusResponse(
                    null,
                    null,
                    null,
                    null,
                    buildCategoryStatuses(null)
            );
        }

        return new MenuIntelligenceCategoryStatusResponse(
                latestRun.getStatus(),
                latestRun.getPeriodStart(),
                latestRun.getPeriodEnd(),
                latestRun.getCompletedAt(),
                buildCategoryStatuses(latestRun)
        );
    }

    /**
     * Builds the status of every intelligence category.
     *
     * A run created before the per-category statuses were recorded
     * keeps a null status in the database, which is reported as
     * NOT_EVALUATED.
     */
    private List<MenuIntelligenceCategoryStatusResponse.CategoryStatus>
            buildCategoryStatuses(MenuIntelligenceAnalysisRun run) {

        return List.of(
                buildCategoryStatus(
                        run,
                        IntelligenceCategory.DISH,
                        run == null
                                ? null
                                : run.getDishIntelligenceStatus(),
                        run == null
                                ? null
                                : run.getDishIntelligenceSkipReason()
                ),
                buildCategoryStatus(
                        run,
                        IntelligenceCategory.OVERALL_MEAL,
                        run == null
                                ? null
                                : run.getOverallMealIntelligenceStatus(),
                        run == null
                                ? null
                                : run.getOverallMealIntelligenceSkipReason()
                ),
                buildCategoryStatus(
                        run,
                        IntelligenceCategory.MENU_COMBINATION,
                        run == null
                                ? null
                                : run.getMenuCombinationIntelligenceStatus(),
                        run == null
                                ? null
                                : run.getMenuCombinationIntelligenceSkipReason()
                )
        );
    }

    private MenuIntelligenceCategoryStatusResponse.CategoryStatus
            buildCategoryStatus(
            MenuIntelligenceAnalysisRun run,
            IntelligenceCategory category,
            IntelligenceCategoryStatus status,
            String skipReason) {

        /*
         * A legacy run has no recorded status. It is reported as NOT
         * EVALUATED rather than as null or as eligible.
         */
        IntelligenceCategoryStatus resolvedStatus =
                status == null
                        ? IntelligenceCategoryStatus.NOT_EVALUATED
                        : status;

        return new MenuIntelligenceCategoryStatusResponse.CategoryStatus(
                category,
                resolvedStatus,
                resolvedStatus == IntelligenceCategoryStatus.ELIGIBLE
                        ? null
                        : skipReason,
                explanationResolver.explain(
                        category,
                        resolvedStatus,
                        skipReason)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<MenuCombinationStatisticsResponse> getCombinationStatistics(
            MealSession mealSession,
            Integer months) {

        Long messId = customerSecurity.getCurrentMessId();

        HistoricalAnalysisWindow window = resolveHistoricalWindow(months);

        return analyticsService.calculateStatistics(
                        messId,
                        window.startDate(),
                        window.endDate())
                .stream()
                .filter(summary -> matchesSession(
                        summary.mealSession(),
                        mealSession))
                .map(this::mapToCombinationStatisticsResponse)
                .toList();
    }

    private MenuCombinationStatisticsResponse
            mapToCombinationStatisticsResponse(
            MenuCombinationSummary summary) {

        List<MenuCombinationSupportingVariationResponse> variations =
                summary.supportingDishVariations()
                        .stream()
                        .map(variation ->
                                new MenuCombinationSupportingVariationResponse(
                                        variation.slot(),
                                        variation.dishId(),
                                        variation.dishName(),
                                        variation.menuOccurrences()))
                        .toList();

        /*
         * The overall meal comments and the comments about the two
         * primary Sabji dishes are reported separately, so the
         * attribution of each comment is never lost.
         */
        List<MenuCombinationCommentResponse> overallComments =
                mapComments(summary.overallComments());

        List<MenuCombinationCommentResponse> pairDishComments =
                mapComments(summary.pairDishComments());

        /*
         * The MealOption is supporting context only. It never affects
         * the identity or the eligibility of the combination.
         */
        List<MenuCombinationMealOptionResponse> mealOptionBreakdown =
                summary.mealOptionBreakdown() == null
                        ? List.of()
                        : summary.mealOptionBreakdown()
                                .entrySet()
                                .stream()
                                .map(entry ->
                                        new MenuCombinationMealOptionResponse(
                                                entry.getKey(),
                                                entry.getValue()))
                                .toList();

        return new MenuCombinationStatisticsResponse(
                summary.combinationKey(),
                summary.mealSession(),
                summary.sabjiOneDishId(),
                summary.sabjiOneDishName(),
                summary.sabjiTwoDishId(),
                summary.sabjiTwoDishName(),
                summary.menuOccurrences(),
                summary.feedbackSubmissions(),
                summary.distinctCustomers(),
                summary.derivedRatingCount(),
                summary.derivedAverageRating(),
                summary.oneStarCount(),
                summary.twoStarCount(),
                summary.threeStarCount(),
                summary.fourStarCount(),
                summary.fiveStarCount(),
                summary.consistencyScore(),
                summary.performanceClassification(),
                variations,
                overallComments,
                pairDishComments,
                mealOptionBreakdown,
                summary.mealOptionAverageDifference()
        );
    }

    /**
     * Maps the sanitized comments of a combination.
     */
    private List<MenuCombinationCommentResponse> mapComments(
            List<ProcessedFeedbackComment> comments) {

        if (comments == null || comments.isEmpty()) {
            return List.of();
        }

        return comments.stream()
                .map(comment -> new MenuCombinationCommentResponse(
                        comment.text(),
                        comment.occurrences()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MenuCombinationHistoryResponse> getCombinationHistory(
            MealSession mealSession,
            Integer months) {

        Long messId = customerSecurity.getCurrentMessId();

        HistoricalAnalysisWindow window = resolveHistoricalWindow(months);

        return analyticsService.calculateHistory(
                        messId,
                        window.startDate(),
                        window.endDate())
                .stream()
                .filter(summary -> matchesSession(
                        summary.mealSession(),
                        mealSession))
                .map(summary -> new MenuCombinationHistoryResponse(
                        summary.combinationKey(),
                        summary.mealSession(),
                        summary.month().toString(),
                        summary.menuOccurrences(),
                        summary.feedbackSubmissions(),
                        summary.derivedRatingCount(),
                        summary.derivedAverageRating(),
                        summary.oneStarCount(),
                        summary.twoStarCount(),
                        summary.threeStarCount(),
                        summary.fourStarCount(),
                        summary.fiveStarCount()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MenuCombinationComparisonResponse> getCombinationComparison(
            MealSession mealSession) {

        Long messId = customerSecurity.getCurrentMessId();

        /*
         * The comparison uses the analysis period of the mess, which
         * is the same period the AI analysis used.
         */
        AnalysisPeriod period = periodResolver.resolve(messId, null);

        List<MenuCombinationSummary> currentSummaries =
                analyticsService.calculateStatistics(
                        messId,
                        period.currentStart(),
                        period.currentEnd());

        List<MenuCombinationSummary> previousSummaries =
                analyticsService.calculateStatistics(
                        messId,
                        period.previousStart(),
                        period.previousEnd());

        return comparisonCalculator
                .compare(currentSummaries, previousSummaries)
                .stream()
                .filter(comparison -> matchesSession(
                        comparison.mealSession(),
                        mealSession))
                .map(this::mapToComparisonResponse)
                .toList();
    }

    private MenuCombinationComparisonResponse mapToComparisonResponse(
            MenuCombinationComparison comparison) {

        return new MenuCombinationComparisonResponse(
                comparison.combinationKey(),
                comparison.mealSession(),
                comparison.sabjiOneDishName(),
                comparison.sabjiTwoDishName(),
                comparison.current() == null
                        ? null
                        : new MenuCombinationComparisonResponse
                                .WindowStatistics(
                                comparison.current().menuOccurrences(),
                                comparison.current().feedbackSubmissions(),
                                comparison.current().derivedRatingCount(),
                                comparison.current().derivedAverageRating()),
                comparison.previous() == null
                        ? null
                        : new MenuCombinationComparisonResponse
                                .WindowStatistics(
                                comparison.previous().menuOccurrences(),
                                comparison.previous().feedbackSubmissions(),
                                comparison.previous().derivedRatingCount(),
                                comparison.previous().derivedAverageRating()),
                comparison.trend()
        );
    }

    /**
     * Resolves the historical window.
     *
     * The window covers the current calendar month and the preceding
     * months. It ends on the last completed day, so the incomplete
     * feedback of the current day is excluded.
     *
     * The window is independent of the saved AI analysis period.
     */
    private HistoricalAnalysisWindow resolveHistoricalWindow(
            Integer months) {

        int resolvedMonths = months == null
                ? DEFAULT_HISTORY_MONTHS
                : months;

        if (resolvedMonths < 1) {
            resolvedMonths = 1;
        }

        if (resolvedMonths > MAX_HISTORY_MONTHS) {
            resolvedMonths = MAX_HISTORY_MONTHS;
        }

        /*
         * The licence tier may allow a shorter window than the
         * application allows. The tier is the narrower of the two, so
         * a tier can only shorten the window, never extend it.
         */
        LicenseEntitlement entitlement = entitlementResolver
                .entitlementOf(customerSecurity.getCurrentMessId());

        resolvedMonths = entitlement.clampHistoryMonths(
                resolvedMonths
        );

        LocalDate today = LocalDate.now(clock);

        return HistoricalAnalysisWindow.ofMonths(resolvedMonths, today);
    }

    /**
     * Matches a meal session against the optional filter.
     *
     * A null filter matches every session. Lunch and Dinner are never
     * merged into one result.
     */
    private boolean matchesSession(
            MealSession session,
            MealSession filter) {

        return filter == null || filter == session;
    }
}
