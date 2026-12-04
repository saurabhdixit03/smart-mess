package com.smartmess.backend.service.intelligence.ai;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartmess.backend.entity.Dish;
import com.smartmess.backend.entity.MenuIntelligenceAnalysisRun;
import com.smartmess.backend.entity.MenuIntelligenceCombinationSuggestion;
import com.smartmess.backend.entity.MenuIntelligenceSuggestion;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.repository.DishRepository;
import com.smartmess.backend.repository.MenuIntelligenceAnalysisRunRepository;
import com.smartmess.backend.repository.MenuIntelligenceCombinationSuggestionRepository;
import com.smartmess.backend.repository.MenuIntelligenceSuggestionRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.intelligence.ai.dto.OverallMealSuggestion;

@Service
public class MenuIntelligenceSuggestionPersistenceService {

    private final MessRepository messRepository;
    private final DishRepository dishRepository;
    private final MenuIntelligenceAnalysisRunRepository analysisRunRepository;
    private final MenuIntelligenceSuggestionRepository suggestionRepository;
    private final MenuIntelligenceCombinationSuggestionRepository
            combinationSuggestionRepository;

    public MenuIntelligenceSuggestionPersistenceService(
            MessRepository messRepository,
            DishRepository dishRepository,
            MenuIntelligenceAnalysisRunRepository analysisRunRepository,
            MenuIntelligenceSuggestionRepository suggestionRepository,
            MenuIntelligenceCombinationSuggestionRepository
                    combinationSuggestionRepository) {

        this.messRepository = messRepository;
        this.dishRepository = dishRepository;
        this.analysisRunRepository = analysisRunRepository;
        this.suggestionRepository = suggestionRepository;
        this.combinationSuggestionRepository =
                combinationSuggestionRepository;
    }

    /**
     * Creates an IN_PROGRESS analysis run.
     * A previously successful or currently running period
     * cannot be processed again.
     *
     * A failed or insufficient-data run is reused, so a period can be
     * analysed again once the underlying issue is resolved or new
     * feedback arrives.
     */
    @Transactional
    public Long startAnalysisRun(
            Long messId,
            LocalDate periodStart,
            LocalDate periodEnd) {

        if (periodStart == null || periodEnd == null || periodStart.isAfter(periodEnd)) {
            throw new IllegalArgumentException("Invalid analysis period.");
        }

        MenuIntelligenceAnalysisRun run = analysisRunRepository
                .findByMessAndPeriodForUpdate(messId, periodStart, periodEnd)
                .orElse(null);

        if (run != null) {

            if (run.getStatus() == AnalysisRunStatus.SUCCESS
                    || run.getStatus() == AnalysisRunStatus.IN_PROGRESS) {

                throw new IllegalStateException(
                        "An analysis run already exists for this mess and period.");
            }

            // Reuse a failed or insufficient-data run.
            suggestionRepository.deleteAllByAnalysisRun_AnalysisRunId(
                    run.getAnalysisRunId());

            /*
             * The combination suggestions of the previous attempt must
             * not survive into the new one.
             */
            combinationSuggestionRepository
                    .deleteAllByAnalysisRun_AnalysisRunId(
                            run.getAnalysisRunId());

            run.setStatus(AnalysisRunStatus.IN_PROGRESS);
            run.setStartedAt(LocalDateTime.now());
            run.setCompletedAt(null);
            run.setSuggestionCount(0);

            return analysisRunRepository.save(run).getAnalysisRunId();
        }

        Mess mess = messRepository.findById(messId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Mess not found: " + messId));

        run = new MenuIntelligenceAnalysisRun();
        run.setMess(mess);
        run.setPeriodStart(periodStart);
        run.setPeriodEnd(periodEnd);
        run.setStatus(AnalysisRunStatus.IN_PROGRESS);
        run.setStartedAt(LocalDateTime.now());
        run.setSuggestionCount(0);

        return analysisRunRepository.save(run).getAnalysisRunId();
    }

    /**
     * Saves all validated suggestions and marks the run SUCCESS.
     * Both operations happen in one transaction.
     */
    @Transactional
    public void completeAnalysisRun(
            Long messId,
            Long analysisRunId,
            ValidatedMenuFeedbackSuggestions suggestions) {

        completeAnalysisRun(
                messId,
                analysisRunId,
                suggestions,
                null
        );
    }

    /**
     * Saves all validated suggestions and marks the run SUCCESS.
     * Both operations happen in one transaction.
     *
     * The per-category outcomes are stored with the run so an
     * eligible category that produced no suggestions remains
     * distinguishable from an ineligible category.
     */
    @Transactional
    public void completeAnalysisRun(
            Long messId,
            Long analysisRunId,
            ValidatedMenuFeedbackSuggestions suggestions,
            List<IntelligenceCategoryOutcome> outcomes) {

        MenuIntelligenceAnalysisRun run =
                getOwnedRun(messId, analysisRunId);

        if (run.getStatus() != AnalysisRunStatus.IN_PROGRESS) {
            throw new IllegalStateException(
                    "Only an in-progress analysis run can be completed.");
        }

        applyCategoryOutcomes(run, outcomes);

        List<MenuIntelligenceSuggestion> entities =
                new ArrayList<>();

        for (ValidatedDishSuggestion dishSuggestion
                : suggestions.dishSuggestions()) {

            Dish dish = dishRepository.findByDishIdAndMess_MessId(
                    dishSuggestion.dishId(),
                    messId
            ).orElseThrow(() -> new IllegalArgumentException(
                    "Dish does not belong to this mess: "
                            + dishSuggestion.dishId()));

            MenuIntelligenceSuggestion entity =
                    createSuggestion(
                            run,
                            dish,
                            dishSuggestion.observation(),
                            dishSuggestion.recommendation(),
                            dishSuggestion.priority()
                    );

            entities.add(entity);
        }

        for (OverallMealSuggestion overallSuggestion
                : suggestions.overallMealSuggestions()) {

            MenuIntelligenceSuggestion entity =
                    createSuggestion(
                            run,
                            null,
                            overallSuggestion.observation(),
                            overallSuggestion.recommendation(),
                            overallSuggestion.priority()
                    );

            entities.add(entity);
        }

        suggestionRepository.saveAll(entities);

        /*
         * The combination suggestions are saved in the same
         * transaction, so a run is never left with a partial result.
         */
        List<MenuIntelligenceCombinationSuggestion> combinationEntities =
                new ArrayList<>();

        for (ValidatedMenuCombinationSuggestion combinationSuggestion
                : suggestions.combinationSuggestions()) {

            combinationEntities.add(
                    createCombinationSuggestion(
                            run,
                            combinationSuggestion
                    )
            );
        }

        combinationSuggestionRepository.saveAll(combinationEntities);

        /*
         * The suggestion count reports every suggestion that this run
         * produced across all three intelligence categories.
         */
        run.setSuggestionCount(
                entities.size() + combinationEntities.size());

        run.setStatus(AnalysisRunStatus.SUCCESS);
        run.setCompletedAt(LocalDateTime.now());

        analysisRunRepository.save(run);
    }

    /**
     * Marks an unfinished run as FAILED.
     * This method is intentionally separate from completion,
     * so a failed completion transaction can be recorded safely.
     */
    @Transactional
    public void markAnalysisRunFailed(
            Long messId,
            Long analysisRunId) {

        MenuIntelligenceAnalysisRun run =
                getOwnedRun(messId, analysisRunId);

        if (run.getStatus() == AnalysisRunStatus.IN_PROGRESS) {
            run.setStatus(AnalysisRunStatus.FAILED);
            run.setCompletedAt(LocalDateTime.now());

            analysisRunRepository.save(run);
        }
    }

    /**
     * Records a run whose intelligence categories all lacked evidence.
     *
     * The run is marked INSUFFICIENT_DATA and the per-category
     * outcomes are stored, so the reason for the skip is preserved.
     * No suggestions are created.
     */
    @Transactional
    public void completeAnalysisRunAsInsufficientData(
            Long messId,
            Long analysisRunId,
            List<IntelligenceCategoryOutcome> outcomes) {

        MenuIntelligenceAnalysisRun run =
                getOwnedRun(messId, analysisRunId);

        if (run.getStatus() != AnalysisRunStatus.IN_PROGRESS) {
            throw new IllegalStateException(
                    "Only an in-progress analysis run can be completed.");
        }

        applyCategoryOutcomes(run, outcomes);

        run.setSuggestionCount(0);
        run.setStatus(AnalysisRunStatus.INSUFFICIENT_DATA);
        run.setCompletedAt(LocalDateTime.now());

        analysisRunRepository.save(run);
    }

    /**
     * Records a run that had sufficient evidence but could not be
     * analysed, for example because the AI provider was unavailable.
     *
     * The per-category outcomes are stored so the eligible categories
     * remain distinguishable from the ineligible ones.
     */
    @Transactional
    public void completeAnalysisRunAsFailed(
            Long messId,
            Long analysisRunId,
            List<IntelligenceCategoryOutcome> outcomes) {

        MenuIntelligenceAnalysisRun run =
                getOwnedRun(messId, analysisRunId);

        if (run.getStatus() != AnalysisRunStatus.IN_PROGRESS) {
            throw new IllegalStateException(
                    "Only an in-progress analysis run can be completed.");
        }

        applyCategoryOutcomes(run, outcomes);

        run.setStatus(AnalysisRunStatus.FAILED);
        run.setCompletedAt(LocalDateTime.now());

        analysisRunRepository.save(run);
    }

    /**
     * Stores the per-category outcomes on the analysis run.
     *
     * A category that was not evaluated keeps the NOT_EVALUATED
     * status, which is also how runs created before per-category
     * statuses were recorded are read.
     */
    private void applyCategoryOutcomes(
            MenuIntelligenceAnalysisRun run,
            List<IntelligenceCategoryOutcome> outcomes) {

        if (outcomes == null) {
            return;
        }

        for (IntelligenceCategoryOutcome outcome : outcomes) {

            if (outcome == null || outcome.category() == null) {
                continue;
            }

            IntelligenceCategoryStatus status =
                    outcome.status() == null
                            ? IntelligenceCategoryStatus.NOT_EVALUATED
                            : outcome.status();

            switch (outcome.category()) {

                case DISH -> {
                    run.setDishIntelligenceStatus(status);
                    run.setDishIntelligenceSkipReason(
                            outcome.skipReason()
                    );
                }

                case OVERALL_MEAL -> {
                    run.setOverallMealIntelligenceStatus(status);
                    run.setOverallMealIntelligenceSkipReason(
                            outcome.skipReason()
                    );
                }

                case MENU_COMBINATION -> {
                    run.setMenuCombinationIntelligenceStatus(status);
                    run.setMenuCombinationIntelligenceSkipReason(
                            outcome.skipReason()
                    );
                }
            }
        }
    }

    private MenuIntelligenceAnalysisRun getOwnedRun(
            Long messId,
            Long analysisRunId) {

        MenuIntelligenceAnalysisRun run =
                analysisRunRepository.findById(analysisRunId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Analysis run not found: " + analysisRunId));

        if (!run.getMess().getMessId().equals(messId)) {
            throw new IllegalArgumentException(
                    "Analysis run does not belong to this mess.");
        }

        return run;
    }

    /**
     * Creates the persisted combination suggestion.
     *
     * The primary pair is stored in canonical sorted order, and the
     * dish snapshot preserves the full composition and the original
     * slot roles.
     */
    private MenuIntelligenceCombinationSuggestion
            createCombinationSuggestion(
            MenuIntelligenceAnalysisRun run,
            ValidatedMenuCombinationSuggestion suggestion) {

        MenuIntelligenceCombinationSuggestion entity =
                new MenuIntelligenceCombinationSuggestion();

        entity.setMess(run.getMess());
        entity.setAnalysisRun(run);
        entity.setCombinationSignature(suggestion.combinationKey());
        entity.setMealSession(suggestion.mealSession());
        entity.setSabjiOneDishId(suggestion.sabjiOneDishId());
        entity.setSabjiOneDishName(suggestion.sabjiOneDishName());
        entity.setSabjiTwoDishId(suggestion.sabjiTwoDishId());
        entity.setSabjiTwoDishName(suggestion.sabjiTwoDishName());
        entity.setDishSnapshot(suggestion.dishSnapshot());
        entity.setObservation(suggestion.observation());
        entity.setRecommendation(suggestion.recommendation());
        entity.setPriority(suggestion.priority());
        entity.setPeriodStart(run.getPeriodStart());
        entity.setPeriodEnd(run.getPeriodEnd());

        return entity;
    }

    private MenuIntelligenceSuggestion createSuggestion(
            MenuIntelligenceAnalysisRun run,
            Dish dish,
            String observation,
            String recommendation,
            com.smartmess.backend.enums.SuggestionPriority priority) {

        MenuIntelligenceSuggestion suggestion =
                new MenuIntelligenceSuggestion();

        suggestion.setMess(run.getMess());
        suggestion.setAnalysisRun(run);
        suggestion.setDish(dish);
        suggestion.setObservation(observation);
        suggestion.setRecommendation(recommendation);
        suggestion.setPriority(priority);
        suggestion.setPeriodStart(run.getPeriodStart());
        suggestion.setPeriodEnd(run.getPeriodEnd());

        return suggestion;
    }
}