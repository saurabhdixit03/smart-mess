package com.smartmess.backend.mapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.config.MenuIntelligenceProperties;
import com.smartmess.backend.service.intelligence.DishFeedbackAiContext;
import com.smartmess.backend.service.intelligence.DishIntelligenceSummary;
import com.smartmess.backend.service.intelligence.FeedbackCommentProcessor;
import com.smartmess.backend.service.intelligence.FeedbackCommentSanitizer;
import com.smartmess.backend.service.intelligence.MenuCombinationAiContext;
import com.smartmess.backend.service.intelligence.MenuFeedbackAiContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceObservation;
import com.smartmess.backend.service.intelligence.ProcessedFeedbackComment;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationEligibilityEvaluator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;
import com.smartmess.backend.repository.projection.OverallMealFeedbackProjection;

@Component
public class MenuFeedbackAiContextMapper {

    private final FeedbackCommentSanitizer feedbackCommentSanitizer;
    private final FeedbackCommentProcessor feedbackCommentProcessor;
    private final MenuIntelligenceProperties properties;
    private final MenuCombinationEligibilityEvaluator combinationEvaluator;
    private final ObjectMapper objectMapper;

    public MenuFeedbackAiContextMapper(
            FeedbackCommentSanitizer feedbackCommentSanitizer,
            FeedbackCommentProcessor feedbackCommentProcessor,
            MenuIntelligenceProperties properties,
            MenuCombinationEligibilityEvaluator combinationEvaluator,
            ObjectMapper objectMapper) {

        this.feedbackCommentSanitizer = feedbackCommentSanitizer;
        this.feedbackCommentProcessor = feedbackCommentProcessor;
        this.properties = properties;
        this.combinationEvaluator = combinationEvaluator;
        this.objectMapper = objectMapper;
    }

    public MenuFeedbackAiContext toAiContext(
            MenuIntelligenceContext context) {

        List<DishFeedbackAiContext> dishFeedback =
                context.dishSummaries()
                        .stream()
                        .filter(summary -> summary.ratingCount()
                                >= properties.getDishRatingThreshold())
                        .map(summary -> toDishFeedbackAiContext(summary, context))
                        .toList();

        List<ProcessedFeedbackComment> sanitizedOverallComments =
                feedbackCommentSanitizer.sanitize(
                        context.overallMealComments()
                );

        long overallCommentCount = sanitizedOverallComments.stream()
                .mapToLong(ProcessedFeedbackComment::occurrences)
                .sum();

        List<ProcessedFeedbackComment> overallMealComments =
                overallCommentCount >= properties.getOverallCommentThreshold()
                        ? sanitizedOverallComments
                        : List.of();

        List<ProcessedFeedbackComment> currentPeriodOverallComments =
                getCurrentPeriodOverallComments(context);

        /*
         * Only eligible combinations enter the AI context. A
         * combination without sufficient evidence is never offered to
         * the model, so the model cannot guess about it.
         */
        List<MenuCombinationAiContext> combinations =
                getEligibleCombinations(context);

        return new MenuFeedbackAiContext(
                context.currentPeriodStart(),
                context.currentPeriodEnd(),
                dishFeedback,
                overallMealComments,
                currentPeriodOverallComments,
                combinations
        );
    }

    /**
     * Builds the AI evidence for the eligible combinations.
     *
     * The eligibility decision is the same one that is recorded on
     * the analysis run, so the model only ever sees the combinations
     * that the backend considers analysable.
     */
    private List<MenuCombinationAiContext> getEligibleCombinations(
            MenuIntelligenceContext context) {

        List<MenuCombinationSummary> combinations =
                context.combinations();

        if (combinations == null || combinations.isEmpty()) {
            return List.of();
        }

        List<MenuCombinationAiContext> result = new ArrayList<>();

        for (MenuCombinationSummary summary : combinations) {

            if (!combinationEvaluator.evaluate(summary).eligible()) {
                continue;
            }

            result.add(toCombinationAiContext(summary));
        }

        return List.copyOf(result);
    }

    private MenuCombinationAiContext toCombinationAiContext(
            MenuCombinationSummary summary) {

        /*
         * The primary pair is exposed in canonical sorted order, which
         * is the same order used by the combination key. The original
         * slot roles are preserved separately in the dish snapshot.
         */
        long lowerId = Math.min(
                summary.sabjiOneDishId(),
                summary.sabjiTwoDishId());

        long upperId = Math.max(
                summary.sabjiOneDishId(),
                summary.sabjiTwoDishId());

        String lowerName = lowerId == summary.sabjiOneDishId()
                ? summary.sabjiOneDishName()
                : summary.sabjiTwoDishName();

        String upperName = upperId == summary.sabjiOneDishId()
                ? summary.sabjiOneDishName()
                : summary.sabjiTwoDishName();

        return new MenuCombinationAiContext(
                summary.combinationKey(),
                summary.mealSession(),
                lowerId,
                lowerName,
                upperId,
                upperName,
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
                summary.mealOptionBreakdown(),
                summary.mealOptionAverageDifference(),
                summary.supportingDishVariations(),
                buildDishSnapshot(summary),
                sanitize(summary.overallComments()),
                sanitize(summary.pairDishComments())
        );
    }

    /**
     * Sanitizes the comments of a combination.
     *
     * The comments were already sanitized when the combination
     * evidence was calculated. Sanitizing them again is idempotent
     * and guarantees that only safe text reaches the model.
     */
    private List<ProcessedFeedbackComment> sanitize(
            List<ProcessedFeedbackComment> comments) {

        if (comments == null || comments.isEmpty()) {
            return List.of();
        }

        return feedbackCommentSanitizer.sanitize(comments);
    }

    /**
     * Builds the JSON snapshot of the full menu composition.
     *
     * The snapshot contains the dish IDs, names and the slot
     * information. The original Sabji slot roles are included only
     * where they were actually observed, so unavailable role
     * information is never invented.
     */
    public String buildDishSnapshot(
            MenuCombinationSummary summary) {

        Map<String, Object> snapshot = new LinkedHashMap<>();

        snapshot.put("combinationKey", summary.combinationKey());
        snapshot.put("mealSession",
                summary.mealSession() == null
                        ? null
                        : summary.mealSession().name());

        /*
         * The canonical pair is always present.
         */
        long lowerId = Math.min(
                summary.sabjiOneDishId(),
                summary.sabjiTwoDishId());

        long upperId = Math.max(
                summary.sabjiOneDishId(),
                summary.sabjiTwoDishId());

        snapshot.put("canonicalPair", List.of(
                canonicalDish(lowerId,
                        lowerId == summary.sabjiOneDishId()
                                ? summary.sabjiOneDishName()
                                : summary.sabjiTwoDishName()),
                canonicalDish(upperId,
                        upperId == summary.sabjiOneDishId()
                                ? summary.sabjiOneDishName()
                                : summary.sabjiTwoDishName())
        ));

        /*
         * The original slot roles are recorded exactly as they were
         * observed. They are not the same as the canonical order.
         */
        Map<String, Object> originalSlots = new LinkedHashMap<>();

        originalSlots.put("SABJI_ONE", canonicalDish(
                summary.sabjiOneDishId(),
                summary.sabjiOneDishName()
        ));

        originalSlots.put("SABJI_TWO", canonicalDish(
                summary.sabjiTwoDishId(),
                summary.sabjiTwoDishName()
        ));

        snapshot.put("originalSlots", originalSlots);

        return writeSnapshot(snapshot);
    }

    private Map<String, Object> canonicalDish(
            Long dishId,
            String dishName) {

        Map<String, Object> dish = new LinkedHashMap<>();

        dish.put("dishId", dishId);
        dish.put("dishName", dishName);

        return dish;
    }

    private String writeSnapshot(Map<String, Object> snapshot) {

        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Failed to serialize the combination dish snapshot.",
                    exception
            );
        }
    }

    private DishFeedbackAiContext toDishFeedbackAiContext(
            DishIntelligenceSummary summary,
            MenuIntelligenceContext context) {

        List<ProcessedFeedbackComment> sanitizedComments =
                feedbackCommentSanitizer.sanitize(summary.comments());

        List<ProcessedFeedbackComment> currentPeriodComments =
                getCurrentPeriodDishComments(summary.dishId(), context);

        return new DishFeedbackAiContext(
                summary.dishName(),
                summary.ratingCount(),
                summary.averageRating(),
                summary.oneStarCount(),
                summary.twoStarCount(),
                summary.threeStarCount(),
                summary.fourStarCount(),
                summary.fiveStarCount(),
                summary.lowRatingPercentage(),
                summary.threeStarOrBelowPercentage(),
                sanitizedComments,
                summary.currentPeriodRatingCount(),
                summary.currentPeriodAverageRating(),
                summary.previousPeriodRatingCount(),
                summary.previousPeriodAverageRating(),
                summary.ratingTrend(),
                currentPeriodComments
        );
    }

    private List<ProcessedFeedbackComment> getCurrentPeriodDishComments(
            Long dishId,
            MenuIntelligenceContext context) {

        if (context.currentPeriodStart() == null
                || context.currentPeriodEnd() == null) {
            return List.of();
        }

        List<String> comments = context.observations()
                .stream()
                .filter(observation -> observation.dishId().equals(dishId))
                .filter(observation -> isInCurrentPeriod(
                        observation.menuDate(),
                        context
                ))
                .map(MenuIntelligenceObservation::comment)
                .filter(comment -> comment != null && !comment.isBlank())
                .toList();

        return feedbackCommentSanitizer.sanitize(
                feedbackCommentProcessor.process(comments)
        );
    }

    private List<ProcessedFeedbackComment> getCurrentPeriodOverallComments(
            MenuIntelligenceContext context) {

        if (context.currentPeriodStart() == null
                || context.currentPeriodEnd() == null) {
            return List.of();
        }

        List<String> comments = context.overallMealFeedbackObservations()
                .stream()
                .filter(observation -> isInCurrentPeriod(
                        observation.getMenuDate(),
                        context
                ))
                .map(OverallMealFeedbackProjection::getComment)
                .filter(comment -> comment != null && !comment.isBlank())
                .toList();

        List<ProcessedFeedbackComment> processedComments =
                feedbackCommentSanitizer.sanitize(
                        feedbackCommentProcessor.process(comments)
                );

        long commentCount = processedComments.stream()
                .mapToLong(ProcessedFeedbackComment::occurrences)
                .sum();

        return commentCount >= properties.getOverallCommentThreshold()
                ? processedComments
                : List.of();
    }

    private boolean isInCurrentPeriod(
            java.time.LocalDate menuDate,
            MenuIntelligenceContext context) {

        return menuDate != null
                && !menuDate.isBefore(context.currentPeriodStart())
                && !menuDate.isAfter(context.currentPeriodEnd());
    }
}
