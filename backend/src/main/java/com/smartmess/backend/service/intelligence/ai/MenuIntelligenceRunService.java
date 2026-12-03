package com.smartmess.backend.service.intelligence.ai;

import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryEligibilityService;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContextBuilder;

import lombok.RequiredArgsConstructor;

/**
 * Owns the menu intelligence analysis run lifecycle.
 *
 * The run is created and locked here, exactly once. When the run is
 * delegated to the AI analysis service, that service continues the
 * existing run rather than starting a new one.
 *
 * This service is always registered, so a run can be recorded even
 * when the AI provider is not configured. A run whose categories all
 * lack evidence is recorded as INSUFFICIENT_DATA without ever calling
 * the model.
 */
@Service
@RequiredArgsConstructor
public class MenuIntelligenceRunService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    MenuIntelligenceRunService.class
            );

    private final MenuIntelligenceContextBuilder contextBuilder;

    private final IntelligenceCategoryEligibilityService
            eligibilityService;

    private final MenuIntelligenceSuggestionPersistenceService
            persistenceService;

    private final ObjectProvider<MenuIntelligenceAnalysisService>
            analysisServiceProvider;

    /**
     * Runs the analysis for a mess over a resolved period.
     *
     * @return true when the run completed successfully
     */
    public boolean analyzeMess(
            Long messId,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            LocalDate previousPeriodStart,
            LocalDate previousPeriodEnd) {

        Long analysisRunId = null;

        try {
            /*
             * The run is created and locked here. The AI analysis
             * service continues this run and never starts another.
             */
            analysisRunId = persistenceService.startAnalysisRun(
                    messId,
                    currentPeriodStart,
                    currentPeriodEnd
            );

            MenuIntelligenceContext context =
                    contextBuilder.buildWithComparison(
                            messId,
                            currentPeriodStart,
                            currentPeriodEnd,
                            previousPeriodStart,
                            previousPeriodEnd
                    );

            List<IntelligenceCategoryOutcome> outcomes =
                    eligibilityService.evaluate(
                            context,
                            List.of()
                    );

            boolean hasEligibleCategory =
                    outcomes.stream()
                            .anyMatch(outcome ->
                                    outcome.status()
                                            == IntelligenceCategoryStatus.ELIGIBLE);

            if (!hasEligibleCategory) {

                persistenceService.completeAnalysisRunAsInsufficientData(
                        messId,
                        analysisRunId,
                        outcomes
                );

                log.info(
                        "Menu intelligence analysis completed with "
                                + "insufficient data. messId={}, "
                                + "analysisRunId={}",
                        messId,
                        analysisRunId
                );

                return true;
            }

            MenuIntelligenceAnalysisService analysisService =
                    analysisServiceProvider.getIfAvailable();

            if (analysisService == null) {

                /*
                 * The evidence was sufficient, but the AI provider is
                 * not available. The run is recorded as failed so the
                 * period can be analysed again later.
                 */
                persistenceService.completeAnalysisRunAsFailed(
                        messId,
                        analysisRunId,
                        outcomes
                );

                log.warn(
                        "Menu intelligence analysis could not run because "
                                + "the AI provider is unavailable. "
                                + "messId={}, analysisRunId={}",
                        messId,
                        analysisRunId
                );

                return false;
            }

            return analysisService.continueAnalysis(
                    messId,
                    analysisRunId,
                    context,
                    outcomes
            );

        } catch (RuntimeException exception) {

            if (analysisRunId != null) {
                try {
                    persistenceService.markAnalysisRunFailed(
                            messId,
                            analysisRunId
                    );
                } catch (RuntimeException failureException) {
                    log.error(
                            "Could not mark analysis run as failed. "
                                    + "messId={}, analysisRunId={}, "
                                    + "failureType={}",
                            messId,
                            analysisRunId,
                            failureException.getClass().getSimpleName()
                    );
                }
            }

            log.error(
                    "Menu intelligence analysis failed. messId={}, "
                            + "analysisRunId={}, failureType={}, "
                            + "message={}",
                    messId,
                    analysisRunId,
                    exception.getClass().getSimpleName(),
                    exception.getMessage(),
                    exception
            );

            return false;
        }
    }

    /**
     * Resolves the category outcome for a category.
     */
    public static IntelligenceCategoryStatus statusOf(
            List<IntelligenceCategoryOutcome> outcomes,
            IntelligenceCategory category) {

        if (outcomes == null) {
            return IntelligenceCategoryStatus.NOT_EVALUATED;
        }

        return outcomes.stream()
                .filter(outcome ->
                        outcome.category() == category)
                .map(IntelligenceCategoryOutcome::status)
                .findFirst()
                .orElse(IntelligenceCategoryStatus.NOT_EVALUATED);
    }

    /**
     * Resolves the skip reason for a category.
     */
    public static String reasonOf(
            List<IntelligenceCategoryOutcome> outcomes,
            IntelligenceCategory category) {

        if (outcomes == null) {
            return null;
        }

        return outcomes.stream()
                .filter(outcome ->
                        outcome.category() == category)
                .map(IntelligenceCategoryOutcome::skipReason)
                .findFirst()
                .orElse(null);
    }
}
