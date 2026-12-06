package com.smartmess.backend.service.intelligence;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;

/**
 * Resolves the human-readable explanation of an intelligence category
 * status.
 *
 * <p>The skip reason code is the stable, machine-readable value that
 * is stored on the analysis run. The explanation is derived from that
 * code in one place, so the wording is consistent across every API
 * response.
 *
 * <p>An unknown code never produces a misleading explanation. It is
 * reported as an unrecognised reason instead.
 */
@Component
public class IntelligenceCategoryExplanationResolver {

    /**
     * The explanation used when a category status was not recorded.
     */
    public static final String EXPLANATION_NOT_EVALUATED =
            "This category was not evaluated in the last analysis. "
                    + "Run a new analysis to evaluate it.";

    /**
     * The explanation used when a category was evaluated and was
     * eligible.
     */
    public static final String EXPLANATION_ELIGIBLE =
            "This category was analysed and produced its own result.";

    /**
     * The explanation used when a category was analysed but produced
     * no actionable suggestion.
     */
    public static final String EXPLANATION_NO_ACTIONABLE_SUGGESTION =
            "This category was analysed, but there was no actionable "
                    + "suggestion to report.";

    /**
     * The explanation used when a skip reason is not recognised.
     */
    public static final String EXPLANATION_UNKNOWN_REASON =
            "This category was skipped for a reason that is not "
                    + "recognised.";

    private static final Map<String, String> EXPLANATIONS = Map.of(
            IntelligenceCategoryEligibilityService
                    .REASON_NO_ELIGIBLE_DISHES,
            "No dish met the minimum rating threshold, so there was "
                    + "no dish evidence to analyse.",

            IntelligenceCategoryEligibilityService
                    .REASON_INSUFFICIENT_OVERALL_COMMENTS,
            "There were not enough overall meal comments to analyse "
                    + "the meal experience as a whole.",

            IntelligenceCategoryEligibilityService
                    .REASON_NO_ELIGIBLE_COMBINATIONS,
            "No menu combination met the minimum serving and feedback "
                    + "thresholds, so there was no combination evidence "
                    + "to analyse.",

            "INSUFFICIENT_MENU_OCCURRENCES",
            "The combination was not served often enough to analyse.",

            "INSUFFICIENT_FEEDBACK_SUBMISSIONS",
            "The combination did not receive enough customer feedback "
                    + "to analyse."
    );

    /**
     * Resolves the explanation of a category status.
     *
     * @param category   the intelligence category
     * @param status     the category status, or null for a legacy run
     * @param skipReason the skip reason code, or null
     * @return the human-readable explanation
     */
    public String explain(
            IntelligenceCategory category,
            IntelligenceCategoryStatus status,
            String skipReason) {

        if (status == null
                || status == IntelligenceCategoryStatus.NOT_EVALUATED) {
            return EXPLANATION_NOT_EVALUATED;
        }

        if (status == IntelligenceCategoryStatus.ELIGIBLE) {
            return EXPLANATION_ELIGIBLE;
        }

        if (skipReason == null || skipReason.isBlank()) {
            return EXPLANATION_UNKNOWN_REASON;
        }

        String explanation = EXPLANATIONS.get(skipReason);

        if (explanation != null) {
            return explanation;
        }

        return EXPLANATION_UNKNOWN_REASON;
    }
}
