package com.smartmess.backend.service.intelligence.combination;

import org.springframework.stereotype.Component;

import com.smartmess.backend.config.MenuIntelligenceProperties;

/**
 * Decides whether a menu combination has enough evidence to be
 * offered to the AI model.
 *
 * The evaluator only reads primary combination metrics. Supporting
 * dish variations and MealOption context never influence eligibility.
 */
@Component
public class MenuCombinationEligibilityEvaluator {

    public static final String REASON_INSUFFICIENT_MENU_OCCURRENCES =
            "INSUFFICIENT_MENU_OCCURRENCES";

    public static final String REASON_INSUFFICIENT_FEEDBACK_SUBMISSIONS =
            "INSUFFICIENT_FEEDBACK_SUBMISSIONS";

    private final MenuIntelligenceProperties properties;

    public MenuCombinationEligibilityEvaluator(
            MenuIntelligenceProperties properties) {

        this.properties = properties;
    }

    public MenuCombinationEligibility evaluate(
            MenuCombinationSummary summary) {

        if (summary == null) {
            throw new IllegalArgumentException(
                    "Combination summary cannot be null.");
        }

        if (summary.menuOccurrences()
                < properties.getCombinationMinMenuOccurrences()) {

            return MenuCombinationEligibility.insufficient(
                    summary.combinationKey(),
                    REASON_INSUFFICIENT_MENU_OCCURRENCES
            );
        }

        if (summary.feedbackSubmissions()
                < properties.getCombinationMinFeedbackSubmissions()) {

            return MenuCombinationEligibility.insufficient(
                    summary.combinationKey(),
                    REASON_INSUFFICIENT_FEEDBACK_SUBMISSIONS
            );
        }

        return MenuCombinationEligibility.eligible(
                summary.combinationKey()
        );
    }
}
