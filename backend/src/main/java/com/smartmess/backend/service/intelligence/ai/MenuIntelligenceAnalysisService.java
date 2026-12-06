package com.smartmess.backend.service.intelligence.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.ai.MenuIntelligenceSuggestionPersistenceService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "spring.ai.model.chat",
        havingValue = "google-genai"
)
public class MenuIntelligenceAnalysisService {

    private final MenuIntelligenceRunService runService;
    private final MenuFeedbackAiProcessingService aiProcessingService;
    private final MenuIntelligenceSuggestionPersistenceService persistenceService;

    public boolean analyzeMess(
            Long messId,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            LocalDate previousPeriodStart,
            LocalDate previousPeriodEnd
    ) {
        return runService.analyzeMess(
                messId,
                currentPeriodStart,
                currentPeriodEnd,
                previousPeriodStart,
                previousPeriodEnd
        );
    }

    /**
     * Continues an analysis run that has already been started.
     *
     * The run is created and locked by the run service. This service
     * only generates the AI suggestions and completes the existing
     * run, so the same run is never started or locked twice.
     */
    public boolean continueAnalysis(
            Long messId,
            Long analysisRunId,
            MenuIntelligenceContext context,
            List<IntelligenceCategoryOutcome> outcomes
    ) {
        try {
            // 1. Generate and validate AI suggestions.
            var suggestions = aiProcessingService.process(context);

            // 2. Persist suggestions and mark the run successful.
            persistenceService.completeAnalysisRun(
                    messId,
                    analysisRunId,
                    suggestions,
                    outcomes
            );

            log.info(
                    "Menu intelligence analysis completed for messId={}, analysisRunId={}",
                    messId,
                    analysisRunId
            );

            return true;

        } catch (RuntimeException exception) {

            // 3. Mark the run failed.
            try {
                persistenceService.markAnalysisRunFailed(
                        messId,
                        analysisRunId
                );
            } catch (RuntimeException failureException) {
                log.error(
                        "Could not mark analysis run as failed. messId={}, analysisRunId={}, failureType={}",
                        messId,
                        analysisRunId,
                        failureException.getClass().getSimpleName()
                );
            }

            log.error(
                    "Menu intelligence analysis failed. messId={}, analysisRunId={}, failureType={}, message={}",
                    messId,
                    analysisRunId,
                    exception.getClass().getSimpleName(),
                    exception.getMessage(),
                    exception
            );

            return false;
        }
    }
}