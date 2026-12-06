package com.smartmess.backend.service.intelligence.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryEligibilityService;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContextBuilder;

@ExtendWith(MockitoExtension.class)
class MenuIntelligenceRunServiceTest {

    @Mock
    private MenuIntelligenceContextBuilder contextBuilder;

    @Mock
    private IntelligenceCategoryEligibilityService eligibilityService;

    @Mock
    private MenuIntelligenceSuggestionPersistenceService persistenceService;

    @Mock
    private MenuIntelligenceAnalysisService analysisService;

    @Mock
    private ObjectProvider<MenuIntelligenceAnalysisService>
            analysisServiceProvider;

    private MenuIntelligenceRunService runService;

    private Long messId;
    private Long analysisRunId;

    private LocalDate currentStart;
    private LocalDate currentEnd;
    private LocalDate previousStart;
    private LocalDate previousEnd;

    private MenuIntelligenceContext context;

    @BeforeEach
    void setUp() {
        messId = 1L;
        analysisRunId = 100L;

        currentStart = LocalDate.of(2026, 11, 26);
        currentEnd = LocalDate.of(2026, 12, 2);
        previousStart = LocalDate.of(2026, 11, 19);
        previousEnd = LocalDate.of(2026, 11, 25);

        context = org.mockito.Mockito.mock(MenuIntelligenceContext.class);

        runService = new MenuIntelligenceRunService(
                contextBuilder,
                eligibilityService,
                persistenceService,
                analysisServiceProvider
        );
    }

    @Test
    void shouldMarkInsufficientDataWhenAllCategoriesIneligible() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.OVERALL_MEAL,
                                "INSUFFICIENT_OVERALL_COMMENTS"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.MENU_COMBINATION,
                                "NO_ELIGIBLE_COMBINATIONS")
                ));

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertTrue(result);

        verify(persistenceService).completeAnalysisRunAsInsufficientData(
                messId,
                analysisRunId,
                List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.OVERALL_MEAL,
                                "INSUFFICIENT_OVERALL_COMMENTS"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.MENU_COMBINATION,
                                "NO_ELIGIBLE_COMBINATIONS")
                )
        );
    }

    @Test
    void shouldNeverCallGeminiWhenAllCategoriesIneligible() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES")
                ));

        runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        verify(analysisServiceProvider, never()).getIfAvailable();
    }

    @Test
    void shouldDelegateToAiWhenAtLeastOneCategoryEligible() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.eligible(
                                IntelligenceCategory.DISH),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.OVERALL_MEAL,
                                "INSUFFICIENT_OVERALL_COMMENTS")
                ));

        when(analysisServiceProvider.getIfAvailable())
                .thenReturn(analysisService);

        when(analysisService.continueAnalysis(
                anyLong(), anyLong(), any(), anyList()))
                .thenReturn(true);

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertTrue(result);

        verify(analysisService).continueAnalysis(
                anyLong(), anyLong(), any(), anyList());
    }

    @Test
    void shouldMarkFailedWhenGeminiUnavailable() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.eligible(
                                IntelligenceCategory.DISH)
                ));

        /*
         * The AI provider is not configured, so no analysis service
         * bean is available.
         */
        when(analysisServiceProvider.getIfAvailable())
                .thenReturn(null);

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertFalse(result);

        verify(persistenceService).completeAnalysisRunAsFailed(
                anyLong(),
                anyLong(),
                anyList()
        );
    }

    @Test
    void shouldEvaluateTheCategoriesUsingTheBuiltContext() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES")));

        runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        /*
         * The eligibility service receives the same context that
         * carries the calculated combination evidence.
         */
        verify(eligibilityService).evaluate(context);
    }

    @Test
    void shouldDelegateToAiWhenOnlyTheCombinationCategoryIsEligible() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.OVERALL_MEAL,
                                "INSUFFICIENT_OVERALL_COMMENTS"),
                        IntelligenceCategoryOutcome.eligible(
                                IntelligenceCategory.MENU_COMBINATION)
                ));

        when(analysisServiceProvider.getIfAvailable())
                .thenReturn(analysisService);

        when(analysisService.continueAnalysis(
                anyLong(), anyLong(), any(), anyList()))
                .thenReturn(true);

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertTrue(result);

        verify(analysisService).continueAnalysis(
                anyLong(), anyLong(), any(), anyList());
    }

    @Test
    void shouldStartTheRunExactlyOnce() {

        stubRunAndContext();

        when(eligibilityService.evaluate(any()))
                .thenReturn(List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES")
                ));

        runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        verify(persistenceService, times(1)).startAnalysisRun(
                messId,
                currentStart,
                currentEnd
        );
    }

    @Test
    void shouldMarkRunFailedWhenContextBuildingFails() {

        when(persistenceService.startAnalysisRun(
                messId, currentStart, currentEnd))
                .thenReturn(analysisRunId);

        when(contextBuilder.buildWithComparison(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        )).thenThrow(new RuntimeException("Context building failed"));

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertFalse(result);

        verify(persistenceService).markAnalysisRunFailed(
                messId, analysisRunId
        );
    }

    @Test
    void shouldNotMarkRunFailedWhenRunCreationFails() {

        when(persistenceService.startAnalysisRun(
                messId, currentStart, currentEnd))
                .thenThrow(new RuntimeException("Could not create run"));

        boolean result = runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertFalse(result);

        verify(persistenceService, never()).markAnalysisRunFailed(
                anyLong(), anyLong()
        );
    }

    @Test
    void shouldResolveCategoryStatusAndReason() {

        List<IntelligenceCategoryOutcome> outcomes = List.of(
                IntelligenceCategoryOutcome.eligible(
                        IntelligenceCategory.DISH),
                IntelligenceCategoryOutcome.ineligible(
                        IntelligenceCategory.OVERALL_MEAL,
                        "INSUFFICIENT_OVERALL_COMMENTS")
        );

        assertTrue(
                MenuIntelligenceRunService.statusOf(
                        outcomes,
                        IntelligenceCategory.DISH
                ) == IntelligenceCategoryStatus.ELIGIBLE);

        assertTrue(
                MenuIntelligenceRunService.statusOf(
                        outcomes,
                        IntelligenceCategory.OVERALL_MEAL
                ) == IntelligenceCategoryStatus.INELIGIBLE);

        assertTrue(
                "INSUFFICIENT_OVERALL_COMMENTS".equals(
                        MenuIntelligenceRunService.reasonOf(
                                outcomes,
                                IntelligenceCategory.OVERALL_MEAL
                        )));
    }

    @Test
    void shouldReturnNotEvaluatedForUnknownCategory() {

        assertTrue(
                MenuIntelligenceRunService.statusOf(
                        List.of(),
                        IntelligenceCategory.MENU_COMBINATION
                ) == IntelligenceCategoryStatus.NOT_EVALUATED);

        assertTrue(
                MenuIntelligenceRunService.statusOf(
                        null,
                        IntelligenceCategory.DISH
                ) == IntelligenceCategoryStatus.NOT_EVALUATED);
    }

    private void stubRunAndContext() {

        when(persistenceService.startAnalysisRun(
                messId, currentStart, currentEnd))
                .thenReturn(analysisRunId);

        when(contextBuilder.buildWithComparison(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        )).thenReturn(context);
    }
}
