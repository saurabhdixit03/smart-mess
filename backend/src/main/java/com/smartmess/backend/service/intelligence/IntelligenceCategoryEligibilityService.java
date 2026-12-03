package com.smartmess.backend.service.intelligence;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.mapper.MenuFeedbackAiContextMapper;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationEligibilityEvaluator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;

/**
 * Evaluates whether each intelligence category has sufficient evidence.
 *
 * The evaluation is independent of the AI services, so it also runs
 * when the AI provider is not configured. This is what allows a run to
 * be recorded as INSUFFICIENT_DATA without ever calling the model.
 *
 * Each category is evaluated on its own evidence. One category being
 * ineligible never prevents another category from being analysed.
 */
@Component
public class IntelligenceCategoryEligibilityService {

    public static final String REASON_NO_ELIGIBLE_DISHES =
            "NO_ELIGIBLE_DISHES";

    public static final String REASON_INSUFFICIENT_OVERALL_COMMENTS =
            "INSUFFICIENT_OVERALL_COMMENTS";

    public static final String REASON_NO_ELIGIBLE_COMBINATIONS =
            "NO_ELIGIBLE_COMBINATIONS";

    private final MenuFeedbackAiContextMapper contextMapper;

    private final MenuCombinationEligibilityEvaluator combinationEvaluator;

    public IntelligenceCategoryEligibilityService(
            MenuFeedbackAiContextMapper contextMapper,
            MenuCombinationEligibilityEvaluator combinationEvaluator) {

        this.contextMapper = contextMapper;
        this.combinationEvaluator = combinationEvaluator;
    }

    /**
     * Evaluates the eligibility of every intelligence category.
     *
     * @param sourceContext the intelligence context for the run
     * @param combinations  the menu combinations for the run, which may
     *                      be empty
     * @return one outcome per intelligence category
     */
    public List<IntelligenceCategoryOutcome> evaluate(
            MenuIntelligenceContext sourceContext,
            List<MenuCombinationSummary> combinations) {

        List<IntelligenceCategoryOutcome> outcomes =
                new ArrayList<>();

        outcomes.add(
                evaluateDishIntelligence(sourceContext)
        );

        outcomes.add(
                evaluateOverallMealIntelligence(sourceContext)
        );

        outcomes.add(
                evaluateMenuCombinationIntelligence(combinations)
        );

        return List.copyOf(outcomes);
    }

    /**
     * Dish Intelligence is eligible when at least one dish has enough
     * ratings. The threshold is applied by the existing context
     * mapper, so the same rule is used here and in the AI context.
     */
    private IntelligenceCategoryOutcome evaluateDishIntelligence(
            MenuIntelligenceContext sourceContext) {

        MenuFeedbackAiContext aiContext =
                contextMapper.toAiContext(sourceContext);

        boolean hasEligibleDish =
                aiContext.dishFeedback() != null
                        && !aiContext.dishFeedback().isEmpty();

        if (hasEligibleDish) {

            return IntelligenceCategoryOutcome.eligible(
                    IntelligenceCategory.DISH
            );
        }

        return IntelligenceCategoryOutcome.ineligible(
                IntelligenceCategory.DISH,
                REASON_NO_ELIGIBLE_DISHES
        );
    }

    /**
     * Overall Meal Intelligence is eligible when the overall meal
     * comments meet the configured comment threshold.
     */
    private IntelligenceCategoryOutcome evaluateOverallMealIntelligence(
            MenuIntelligenceContext sourceContext) {

        MenuFeedbackAiContext aiContext =
                contextMapper.toAiContext(sourceContext);

        boolean hasEligibleComments =
                hasComments(aiContext.overallMealComments())
                        || hasComments(
                                aiContext.currentPeriodOverallComments()
                        );

        if (hasEligibleComments) {

            return IntelligenceCategoryOutcome.eligible(
                    IntelligenceCategory.OVERALL_MEAL
            );
        }

        return IntelligenceCategoryOutcome.ineligible(
                IntelligenceCategory.OVERALL_MEAL,
                REASON_INSUFFICIENT_OVERALL_COMMENTS
        );
    }

    /**
     * Menu Combination Intelligence is eligible when at least one
     * combination passes the combination eligibility thresholds.
     */
    private IntelligenceCategoryOutcome evaluateMenuCombinationIntelligence(
            List<MenuCombinationSummary> combinations) {

        if (combinations == null || combinations.isEmpty()) {

            return IntelligenceCategoryOutcome.ineligible(
                    IntelligenceCategory.MENU_COMBINATION,
                    REASON_NO_ELIGIBLE_COMBINATIONS
            );
        }

        boolean hasEligibleCombination =
                combinations.stream()
                        .map(combinationEvaluator::evaluate)
                        .anyMatch(eligibility -> eligibility.eligible());

        if (hasEligibleCombination) {

            return IntelligenceCategoryOutcome.eligible(
                    IntelligenceCategory.MENU_COMBINATION
            );
        }

        return IntelligenceCategoryOutcome.ineligible(
                IntelligenceCategory.MENU_COMBINATION,
                REASON_NO_ELIGIBLE_COMBINATIONS
        );
    }

    private boolean hasComments(
            List<ProcessedFeedbackComment> comments) {

        return comments != null && !comments.isEmpty();
    }
}
