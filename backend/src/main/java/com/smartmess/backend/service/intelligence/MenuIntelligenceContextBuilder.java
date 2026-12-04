package com.smartmess.backend.service.intelligence;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.projection.CombinationCommentProjection;
import com.smartmess.backend.repository.projection.CombinationObservationProjection;
import com.smartmess.backend.repository.projection.DishFeedbackObservationProjection;
import com.smartmess.backend.repository.projection.OverallMealFeedbackProjection;
import com.smartmess.backend.service.intelligence.combination.CombinationComment;
import com.smartmess.backend.service.intelligence.combination.CombinationObservation;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationCalculator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;

@Component
public class MenuIntelligenceContextBuilder {

    private final DishFeedbackRatingRepository dishFeedbackRatingRepository;
    private final MealFeedbackRepository mealFeedbackRepository;
    private final DishIntelligenceCalculator dishIntelligenceCalculator;
    private final FeedbackCommentProcessor feedbackCommentProcessor;
    private final MenuCombinationCalculator menuCombinationCalculator;

    public MenuIntelligenceContextBuilder(
            DishFeedbackRatingRepository dishFeedbackRatingRepository,
            MealFeedbackRepository mealFeedbackRepository,
            DishIntelligenceCalculator dishIntelligenceCalculator,
            FeedbackCommentProcessor feedbackCommentProcessor,
            MenuCombinationCalculator menuCombinationCalculator) {

        this.dishFeedbackRatingRepository = dishFeedbackRatingRepository;
        this.mealFeedbackRepository = mealFeedbackRepository;
        this.dishIntelligenceCalculator = dishIntelligenceCalculator;
        this.feedbackCommentProcessor = feedbackCommentProcessor;
        this.menuCombinationCalculator = menuCombinationCalculator;
    }

    public MenuIntelligenceContext build(Long messId) {

        List<MenuIntelligenceObservation> observations = getObservations(messId);

        List<DishIntelligenceSummary> dishSummaries =
                dishIntelligenceCalculator.calculate(observations);

        return buildContext(
                messId,
                observations,
                dishSummaries,
                List.of(),
                null,
                null
        );
    }

    public MenuIntelligenceContext buildWithComparison(
            Long messId,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            LocalDate previousPeriodStart,
            LocalDate previousPeriodEnd) {

        List<MenuIntelligenceObservation> observations = getObservations(messId);

        List<DishIntelligenceSummary> dishSummaries =
                dishIntelligenceCalculator.calculateWithComparison(
                        observations,
                        currentPeriodStart,
                        currentPeriodEnd,
                        previousPeriodStart,
                        previousPeriodEnd
                );

        /*
         * The combination evidence is calculated once, for the current
         * analysis period, and the same summaries are shared with the
         * category eligibility evaluation and the AI context.
         */
        List<MenuCombinationSummary> combinations =
                calculateCombinations(
                        messId,
                        currentPeriodStart,
                        currentPeriodEnd
                );

        return buildContext(
                messId,
                observations,
                dishSummaries,
                combinations,
                currentPeriodStart,
                currentPeriodEnd
        );
    }

    /**
     * Calculates the menu combination evidence for one analysis
     * period.
     *
     * The observations and comments are read inside the analysis
     * period, so the combination evidence describes exactly the
     * period that is analysed.
     */
    private List<MenuCombinationSummary> calculateCombinations(
            Long messId,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd) {

        List<CombinationObservationProjection> observationProjections =
                dishFeedbackRatingRepository.getCombinationObservations(
                        messId,
                        currentPeriodStart,
                        currentPeriodEnd
                );

        List<CombinationObservation> combinationObservations =
                observationProjections.stream()
                        .map(projection -> new CombinationObservation(
                                projection.getMealFeedbackId(),
                                projection.getMenuId(),
                                projection.getMealSession(),
                                projection.getCustomerId(),
                                projection.getMealOption(),
                                projection.getDishId(),
                                projection.getRating(),
                                projection.getSabjiOneDishId(),
                                projection.getSabjiOneDishName(),
                                projection.getSabjiTwoDishId(),
                                projection.getSabjiTwoDishName(),
                                projection.getDalDishId(),
                                projection.getDalDishName(),
                                projection.getRiceDishId(),
                                projection.getRiceDishName(),
                                projection.getSweetDishId(),
                                projection.getSweetDishName()
                        ))
                        .toList();

        List<CombinationCommentProjection> commentProjections =
                mealFeedbackRepository.getCombinationComments(
                        messId,
                        currentPeriodStart,
                        currentPeriodEnd
                );

        List<CombinationComment> combinationComments =
                commentProjections.stream()
                        .map(projection -> new CombinationComment(
                                projection.getMealFeedbackId(),
                                projection.getMenuId(),
                                projection.getMealSession(),
                                projection.getCustomerId(),
                                projection.getCommentedDishId(),
                                projection.getComment()
                        ))
                        .toList();

        return menuCombinationCalculator.calculate(
                combinationObservations,
                combinationComments
        );
    }

    private List<MenuIntelligenceObservation> getObservations(Long messId) {

        List<DishFeedbackObservationProjection> projections =
                dishFeedbackRatingRepository.getDishFeedbackObservations(messId);

        return projections.stream()
                .map(projection -> new MenuIntelligenceObservation(
                        projection.getMealFeedbackId(),
                        projection.getMenuId(),
                        projection.getMenuDate(),
                        projection.getMealSession(),
                        projection.getDishId(),
                        projection.getDishName(),
                        projection.getRating(),
                        projection.getComment()
                ))
                .toList();
    }

    private MenuIntelligenceContext buildContext(
            Long messId,
            List<MenuIntelligenceObservation> observations,
            List<DishIntelligenceSummary> dishSummaries,
            List<MenuCombinationSummary> combinations,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd) {

        List<String> rawOverallComments =
                mealFeedbackRepository.getOverallMealComments(messId);

        List<ProcessedFeedbackComment> overallMealComments =
                feedbackCommentProcessor.process(rawOverallComments);

        List<OverallMealFeedbackProjection> overallMealFeedbackObservations =
                mealFeedbackRepository.getOverallMealFeedbackObservations(messId);

        return new MenuIntelligenceContext(
                messId,
                observations,
                dishSummaries,
                overallMealComments,
                overallMealFeedbackObservations,
                combinations,
                currentPeriodStart,
                currentPeriodEnd
        );
    }
}
