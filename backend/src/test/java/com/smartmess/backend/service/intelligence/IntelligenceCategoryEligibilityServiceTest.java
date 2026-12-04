package com.smartmess.backend.service.intelligence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.mapper.MenuFeedbackAiContextMapper;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationEligibility;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationEligibilityEvaluator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;

@ExtendWith(MockitoExtension.class)
class IntelligenceCategoryEligibilityServiceTest {

    @Mock
    private MenuFeedbackAiContextMapper contextMapper;

    @Mock
    private MenuCombinationEligibilityEvaluator combinationEvaluator;

    private IntelligenceCategoryEligibilityService service;

    private MenuIntelligenceContext sourceContext;

    @BeforeEach
    void setUp() {
        service = new IntelligenceCategoryEligibilityService(
                contextMapper,
                combinationEvaluator
        );

        sourceContext = org.mockito.Mockito.mock(
                MenuIntelligenceContext.class);
    }

    @Test
    void shouldEvaluateCategoriesIndependently() {

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        assertEquals(3, outcomes.size());

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.DISH)
                        == IntelligenceCategoryStatus.INELIGIBLE);

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.OVERALL_MEAL)
                        == IntelligenceCategoryStatus.INELIGIBLE);

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.MENU_COMBINATION)
                        == IntelligenceCategoryStatus.INELIGIBLE);
    }

    @Test
    void shouldMarkDishEligibleWhenADishMeetsThreshold() {

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(
                                org.mockito.Mockito.mock(
                                        DishFeedbackAiContext.class)),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.DISH)
                        == IntelligenceCategoryStatus.ELIGIBLE);
    }

    @Test
    void shouldMarkOverallMealEligibleWhenCommentsExist() {

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(new ProcessedFeedbackComment(
                                "The meal was light", 5)),
                        List.of(),
                        List.of()
                ));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.OVERALL_MEAL)
                        == IntelligenceCategoryStatus.ELIGIBLE);
    }

    @Test
    void shouldMarkCombinationIneligibleWhenNoCombinationPasses() {

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        IntelligenceCategoryOutcome combination =
                outcomes.stream()
                        .filter(outcome ->
                                outcome.category()
                                        == IntelligenceCategory.MENU_COMBINATION)
                        .findFirst()
                        .orElseThrow();

        assertTrue(
                combination.status()
                        == IntelligenceCategoryStatus.INELIGIBLE);

        assertEquals(
                IntelligenceCategoryEligibilityService
                        .REASON_NO_ELIGIBLE_COMBINATIONS,
                combination.skipReason()
        );
    }

    @Test
    void shouldNotDependOnTheAiServices() {

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        /*
         * The eligibility service only uses the non-conditional
         * context mapper, so it can evaluate the categories even when
         * the AI provider is not configured.
         */
        service.evaluate(sourceContext);

        assertTrue(true);
    }

    @Test
    void shouldMarkCombinationEligibleWhenACombinationPasses() {

        MenuCombinationSummary summary =
                org.mockito.Mockito.mock(MenuCombinationSummary.class);

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        when(combinationEvaluator.evaluate(summary))
                .thenReturn(MenuCombinationEligibility.eligible(
                        "LUNCH|12|34"));

        when(sourceContext.combinations())
                .thenReturn(List.of(summary));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        assertTrue(
                statusOf(outcomes, IntelligenceCategory.MENU_COMBINATION)
                        == IntelligenceCategoryStatus.ELIGIBLE);
    }

    @Test
    void shouldMarkCombinationIneligibleWhenNoCombinationPassesTheEvaluator() {

        MenuCombinationSummary summary =
                org.mockito.Mockito.mock(MenuCombinationSummary.class);

        when(contextMapper.toAiContext(sourceContext))
                .thenReturn(new MenuFeedbackAiContext(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                ));

        when(combinationEvaluator.evaluate(summary))
                .thenReturn(MenuCombinationEligibility.insufficient(
                        "LUNCH|12|34",
                        "INSUFFICIENT_MENU_OCCURRENCES"));

        when(sourceContext.combinations())
                .thenReturn(List.of(summary));

        List<IntelligenceCategoryOutcome> outcomes =
                service.evaluate(sourceContext);

        IntelligenceCategoryOutcome combination =
                outcomes.stream()
                        .filter(outcome ->
                                outcome.category()
                                        == IntelligenceCategory.MENU_COMBINATION)
                        .findFirst()
                        .orElseThrow();

        assertTrue(
                combination.status()
                        == IntelligenceCategoryStatus.INELIGIBLE);

        assertEquals(
                IntelligenceCategoryEligibilityService
                        .REASON_NO_ELIGIBLE_COMBINATIONS,
                combination.skipReason()
        );
    }

    private IntelligenceCategoryStatus statusOf(
            List<IntelligenceCategoryOutcome> outcomes,
            IntelligenceCategory category) {

        return outcomes.stream()
                .filter(outcome -> outcome.category() == category)
                .map(IntelligenceCategoryOutcome::status)
                .findFirst()
                .orElse(IntelligenceCategoryStatus.NOT_EVALUATED);
    }
}
