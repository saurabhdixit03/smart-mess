package com.smartmess.backend.service.intelligence.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;

@ExtendWith(MockitoExtension.class)
class MenuIntelligenceAnalysisServiceTest {

    @Mock
    private MenuIntelligenceRunService runService;

    @Mock
    private MenuFeedbackAiProcessingService aiProcessingService;

    @Mock
    private MenuIntelligenceSuggestionPersistenceService persistenceService;

    private MenuIntelligenceAnalysisService analysisService;

    private Long messId;
    private Long analysisRunId;

    private LocalDate currentStart;
    private LocalDate currentEnd;
    private LocalDate previousStart;
    private LocalDate previousEnd;

    private MenuIntelligenceContext context;
    private ValidatedMenuFeedbackSuggestions suggestions;
    private List<IntelligenceCategoryOutcome> outcomes;

    @BeforeEach
    void setUp() {
        messId = 1L;
        analysisRunId = 100L;

        currentStart = LocalDate.of(2026, 10, 25);
        currentEnd = LocalDate.of(2026, 10, 31);
        previousStart = LocalDate.of(2026, 10, 18);
        previousEnd = LocalDate.of(2026, 10, 24);

        context = org.mockito.Mockito.mock(MenuIntelligenceContext.class);
        suggestions = org.mockito.Mockito.mock(ValidatedMenuFeedbackSuggestions.class);
        outcomes = List.of();

        analysisService = new MenuIntelligenceAnalysisService(
                runService,
                aiProcessingService,
                persistenceService
        );
    }

    @Test
    void shouldDelegateRunLifecycleToRunService() {
        when(runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        )).thenReturn(true);

        boolean result = analysisService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertTrue(result);

        verify(runService).analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );
    }

    @Test
    void shouldCompleteAnalysisSuccessfully() {
        when(aiProcessingService.process(context)).thenReturn(suggestions);

        boolean result = analysisService.continueAnalysis(
                messId,
                analysisRunId,
                context,
                outcomes
        );

        assertTrue(result);

        verify(aiProcessingService).process(context);

        verify(persistenceService).completeAnalysisRun(
                messId,
                analysisRunId,
                suggestions,
                outcomes
        );
    }

    @Test
    void shouldNotStartOrLockTheRunAgainWhenContinuing() {
        when(aiProcessingService.process(context)).thenReturn(suggestions);

        analysisService.continueAnalysis(
                messId,
                analysisRunId,
                context,
                outcomes
        );

        /*
         * The run is created and locked by the run service only.
         */
        verify(persistenceService, org.mockito.Mockito.never())
                .startAnalysisRun(
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldMarkAnalysisRunFailedWhenAiProcessingFails() {
        when(aiProcessingService.process(context))
                .thenThrow(new RuntimeException("AI processing failed"));

        boolean result = analysisService.continueAnalysis(
                messId,
                analysisRunId,
                context,
                outcomes
        );

        assertFalse(result);

        verify(persistenceService).markAnalysisRunFailed(
                messId, analysisRunId
        );
    }

    @Test
    void shouldMarkAnalysisRunFailedWhenSuggestionPersistenceFails() {
        when(aiProcessingService.process(context)).thenReturn(suggestions);

        org.mockito.Mockito.doThrow(
                new RuntimeException("Suggestion persistence failed")
        ).when(persistenceService).completeAnalysisRun(
                messId, analysisRunId, suggestions, outcomes
        );

        boolean result = analysisService.continueAnalysis(
                messId,
                analysisRunId,
                context,
                outcomes
        );

        assertFalse(result);

        verify(persistenceService).markAnalysisRunFailed(
                messId, analysisRunId
        );
    }

    @Test
    void shouldDelegateRunFailureHandlingToRunService() {
        /*
         * The run service owns the run lifecycle, including the
         * handling of a failed run creation. The analysis service is
         * a thin delegate and does not start or lock the run itself.
         */
        when(runService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        )).thenReturn(false);

        boolean result = analysisService.analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        assertFalse(result);

        verify(runService).analyzeMess(
                messId,
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
        );

        verifyNoInteractions(persistenceService);
    }
}
