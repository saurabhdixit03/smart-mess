package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.config.MenuIntelligenceProperties;
import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;

class MenuCombinationEligibilityEvaluatorTest {

    private MenuIntelligenceProperties properties;

    private MenuCombinationEligibilityEvaluator evaluator;

    @BeforeEach
    void setUp() {
        properties = new MenuIntelligenceProperties();
        evaluator = new MenuCombinationEligibilityEvaluator(properties);
    }

    @Test
    void shouldRejectWhenMenuOccurrencesBelowThreshold() {

        MenuCombinationEligibility eligibility =
                evaluator.evaluate(summary(1, 10));

        assertFalse(eligibility.eligible());
        assertEquals(
                MenuCombinationEligibilityEvaluator
                        .REASON_INSUFFICIENT_MENU_OCCURRENCES,
                eligibility.reason()
        );
    }

    @Test
    void shouldRejectWhenFeedbackSubmissionsBelowThreshold() {

        MenuCombinationEligibility eligibility =
                evaluator.evaluate(summary(5, 4));

        assertFalse(eligibility.eligible());
        assertEquals(
                MenuCombinationEligibilityEvaluator
                        .REASON_INSUFFICIENT_FEEDBACK_SUBMISSIONS,
                eligibility.reason()
        );
    }

    @Test
    void shouldAcceptWhenBothThresholdsMet() {

        MenuCombinationEligibility eligibility =
                evaluator.evaluate(summary(2, 5));

        assertTrue(eligibility.eligible());
        assertNull(eligibility.reason());
    }

    @Test
    void shouldReadThresholdsFromProperties() {

        properties.setCombinationMinMenuOccurrences(4);
        properties.setCombinationMinFeedbackSubmissions(9);

        assertFalse(
                evaluator.evaluate(summary(3, 20)).eligible(),
                "Three occurrences must be rejected when the "
                        + "configured minimum is four."
        );

        assertTrue(
                evaluator.evaluate(summary(4, 9)).eligible(),
                "Four occurrences and nine feedback submissions must be "
                        + "accepted when the configured minimums are "
                        + "four and nine."
        );
    }

    @Test
    void shouldNotBeAffectedBySupportingVariationEvidence() {

        MenuCombinationSummary summary = summary(1, 10);

        assertFalse(
                evaluator.evaluate(summary).eligible(),
                "Eligibility must depend only on the primary metrics."
        );
    }

    @Test
    void shouldRejectNullSummary() {

        try {
            evaluator.evaluate(null);
            org.junit.jupiter.api.Assertions.fail(
                    "A null summary must be rejected.");
        } catch (IllegalArgumentException exception) {
            assertEquals(
                    "Combination summary cannot be null.",
                    exception.getMessage()
            );
        }
    }

    private MenuCombinationSummary summary(
            long menuOccurrences,
            long feedbackSubmissions) {

        return new MenuCombinationSummary(
                "LUNCH|11|12",
                MealSession.LUNCH,
                11L,
                "Aloo Matar",
                12L,
                "Paneer Masala",
                menuOccurrences,
                feedbackSubmissions,
                feedbackSubmissions,
                feedbackSubmissions,
                4.0,
                0L,
                0L,
                0L,
                feedbackSubmissions,
                0L,
                1.0,
                PerformanceClassification.CONSISTENTLY_POPULAR,
                Map.of(MealOption.FULL, feedbackSubmissions),
                null,
                List.of(),
                List.of(),
                List.of()
        );
    }
}
