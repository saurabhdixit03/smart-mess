
package com.smartmess.backend.service.intelligence.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.service.intelligence.DishFeedbackAiContext;
import com.smartmess.backend.service.intelligence.DishIntelligenceSummary;
import com.smartmess.backend.service.intelligence.MenuCombinationAiContext;
import com.smartmess.backend.service.intelligence.MenuFeedbackAiContext;
import com.smartmess.backend.service.intelligence.MenuIntelligenceContext;
import com.smartmess.backend.service.intelligence.ai.MenuFeedbackAiResponseValidator;
import com.smartmess.backend.service.intelligence.ai.ValidatedDishSuggestion;
import com.smartmess.backend.service.intelligence.ai.ValidatedMenuCombinationSuggestion;
import com.smartmess.backend.service.intelligence.ai.ValidatedMenuFeedbackSuggestions;
import com.smartmess.backend.service.intelligence.ai.dto.DishSuggestion;
import com.smartmess.backend.service.intelligence.ai.dto.MenuCombinationSuggestion;
import com.smartmess.backend.service.intelligence.ai.dto.MenuFeedbackAiResponse;
import com.smartmess.backend.service.intelligence.ai.dto.OverallMealSuggestion;
import com.smartmess.backend.enums.SuggestionPriority;

class MenuFeedbackAiResponseValidatorTest {

    private MenuFeedbackAiResponseValidator validator;

    private MenuIntelligenceContext sourceContext;
    private MenuFeedbackAiContext aiContext;

    @BeforeEach
    void setUp() {
        validator = new MenuFeedbackAiResponseValidator();

        DishIntelligenceSummary paneer = createDishSummary(
                12L, "Paneer Masala");

        DishIntelligenceSummary dal = createDishSummary(
                18L, "Dal Fry");

        sourceContext = createSourceContext(paneer, dal);

        aiContext = createAiContext(
                createDishAiContext("Paneer Masala"),
                createDishAiContext("Dal Fry"));
    }

    @Test
    void shouldMapValidDishSuggestionToCorrectDishId() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        "Customers frequently mention excessive oil.",
                        "Reduce oil during preparation.",
                        SuggestionPriority.HIGH)),
                List.of(),
                List.of());

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, aiContext);

        assertEquals(1, result.dishSuggestions().size());

        ValidatedDishSuggestion suggestion =
                result.dishSuggestions().get(0);

        assertEquals(12L, suggestion.dishId());
        assertEquals("Paneer Masala", suggestion.dishName());
        assertEquals(SuggestionPriority.HIGH, suggestion.priority());
    }

    @Test
    void shouldRejectUnknownDishName() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Butter Masala",
                        "Some observation",
                        "Some recommendation",
                        SuggestionPriority.MEDIUM)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectDishNotIncludedInAiContext() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Aloo Gobi",
                        "Some observation",
                        "Some recommendation",
                        SuggestionPriority.LOW)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectDuplicateSuggestionsForSameDish() {

        DishSuggestion first = new DishSuggestion(
                "Paneer Masala",
                "Too oily",
                "Reduce oil",
                SuggestionPriority.HIGH);

        DishSuggestion second = new DishSuggestion(
                "Paneer Masala",
                "Not spicy enough",
                "Adjust spices",
                SuggestionPriority.MEDIUM);

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(first, second),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectAmbiguousDishNames() {

        DishIntelligenceSummary duplicatePaneer =
                createDishSummary(99L, "paneer   masala");

        MenuIntelligenceContext ambiguousContext =
                createSourceContext(
                        createDishSummary(12L, "Paneer Masala"),
                        duplicatePaneer,
                        createDishSummary(18L, "Dal Fry"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        "Some observation",
                        "Some recommendation",
                        SuggestionPriority.HIGH)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, ambiguousContext, aiContext));
    }

    @Test
    void shouldRejectMissingDishObservation() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        " ",
                        "Reduce oil",
                        SuggestionPriority.HIGH)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectMissingDishRecommendation() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        "Too oily",
                        null,
                        SuggestionPriority.HIGH)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectMissingPriority() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        "Too oily",
                        "Reduce oil",
                        null)),
                List.of(),
                List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(response, sourceContext, aiContext));
    }

    @Test
    void shouldRejectNullResponseAndNullSuggestionLists() {

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(null, sourceContext, aiContext));

        MenuFeedbackAiResponse nullDishList =
                new MenuFeedbackAiResponse(null, List.of(), List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        nullDishList, sourceContext, aiContext));

        MenuFeedbackAiResponse nullOverallList =
                new MenuFeedbackAiResponse(List.of(), null, List.of());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        nullOverallList, sourceContext, aiContext));
    }

    @Test
    void shouldAcceptOverallMealSuggestions() {

        OverallMealSuggestion overallSuggestion =
                new OverallMealSuggestion(
                        "Customers mention inconsistent spice levels.",
                        "Standardize spice measurements.",
                        SuggestionPriority.MEDIUM);

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(overallSuggestion),
                List.of());

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, aiContext);

        assertEquals(0, result.dishSuggestions().size());
        assertEquals(1, result.overallMealSuggestions().size());

        assertEquals(
                SuggestionPriority.MEDIUM,
                result.overallMealSuggestions().get(0).priority());
    }

    @Test
    void shouldAcceptEmptySuggestionLists() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of());

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, aiContext);

        assertEquals(0, result.dishSuggestions().size());
        assertEquals(0, result.overallMealSuggestions().size());
    }

    private DishIntelligenceSummary createDishSummary(
            Long dishId,
            String dishName) {

        return new DishIntelligenceSummary(
                dishId,
                dishName,
                10L,
                4.0,
                0L,
                1L,
                2L,
                3L,
                4L,
                10.0,
                30.0,
                List.of(),
                2L,
                3.5,
                3L,
                4.0,
                "DECLINED");
    }

    private DishFeedbackAiContext createDishAiContext(String dishName) {

        return new DishFeedbackAiContext(
                dishName,
                10L,
                4.0,
                0L,
                1L,
                2L,
                3L,
                4L,
                10.0,
                30.0,
                List.of(),
                2L,
                3.5,
                3L,
                4.0,
                "DECLINED",
                List.of());
    }

    @Test
    void shouldTreatMissingCombinationSuggestionsAsEmptyList() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                null);

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, aiContext);

        assertEquals(0, result.combinationSuggestions().size());
    }

    @Test
    void shouldMapValidCombinationSuggestionToTheEligibleCombination() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        "LUNCH|12|34",
                        "The combination performs consistently well.",
                        "Keep this combination in rotation.",
                        SuggestionPriority.HIGH)));

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, contextWithCombinations);

        assertEquals(1, result.combinationSuggestions().size());

        ValidatedMenuCombinationSuggestion suggestion =
                result.combinationSuggestions().get(0);

        assertEquals("LUNCH|12|34", suggestion.combinationKey());

        assertEquals(
                com.smartmess.backend.enums.MealSession.LUNCH,
                suggestion.mealSession());

        /*
         * The primary pair is stored in canonical sorted order.
         */
        assertEquals(12L, suggestion.sabjiOneDishId());
        assertEquals("Aloo Gobi", suggestion.sabjiOneDishName());
        assertEquals(34L, suggestion.sabjiTwoDishId());
        assertEquals("Paneer Masala", suggestion.sabjiTwoDishName());

        assertEquals(
                "{\"combinationKey\":\"LUNCH|12|34\"}",
                suggestion.dishSnapshot());

        assertEquals(SuggestionPriority.HIGH, suggestion.priority());
    }

    @Test
    void shouldRejectUnknownCombinationId() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        "DINNER|99|100",
                        "Some observation",
                        "Some recommendation",
                        SuggestionPriority.HIGH)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectDuplicateCombinationSuggestions() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(
                        new MenuCombinationSuggestion(
                                "LUNCH|12|34",
                                "Too oily",
                                "Reduce oil",
                                SuggestionPriority.HIGH),
                        new MenuCombinationSuggestion(
                                "LUNCH|12|34",
                                "Not spicy enough",
                                "Adjust spices",
                                SuggestionPriority.MEDIUM)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectCombinationSuggestionWithMissingObservation() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        "LUNCH|12|34",
                        " ",
                        "Some recommendation",
                        SuggestionPriority.HIGH)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectCombinationSuggestionWithMissingRecommendation() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        "LUNCH|12|34",
                        "Some observation",
                        null,
                        SuggestionPriority.HIGH)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectCombinationSuggestionWithMissingPriority() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        "LUNCH|12|34",
                        "Some observation",
                        "Some recommendation",
                        null)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectCombinationSuggestionWithBlankCombinationId() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                List.of(new MenuCombinationSuggestion(
                        " ",
                        "Some observation",
                        "Some recommendation",
                        SuggestionPriority.HIGH)));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldRejectNullCombinationSuggestion() {

        MenuFeedbackAiContext contextWithCombinations =
                createAiContextWithCombinations(
                        createCombinationAiContext("LUNCH|12|34"));

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(),
                List.of(),
                java.util.Arrays.asList((MenuCombinationSuggestion) null));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(
                        response, sourceContext, contextWithCombinations));
    }

    @Test
    void shouldKeepExistingDishBehaviourWhenCombinationSuggestionsAreAbsent() {

        MenuFeedbackAiResponse response = new MenuFeedbackAiResponse(
                List.of(new DishSuggestion(
                        "Paneer Masala",
                        "Too oily",
                        "Reduce oil",
                        SuggestionPriority.HIGH)),
                List.of(),
                null);

        ValidatedMenuFeedbackSuggestions result = validator.validate(
                response, sourceContext, aiContext);

        assertEquals(1, result.dishSuggestions().size());
        assertEquals(12L, result.dishSuggestions().get(0).dishId());
        assertEquals(0, result.combinationSuggestions().size());
    }

    private MenuIntelligenceContext createSourceContext(
            DishIntelligenceSummary... summaries) {

        return new MenuIntelligenceContext(
                999L,
                List.of(),
                List.of(summaries),
                List.of(),
                List.of(),
                List.of(),
                null,
                null);
    }

    private MenuFeedbackAiContext createAiContext(
            DishFeedbackAiContext... dishes) {

        return new MenuFeedbackAiContext(
                null,
                null,
                List.of(dishes),
                List.of(),
                List.of(),
                List.of());
    }

    private MenuFeedbackAiContext createAiContextWithCombinations(
            MenuCombinationAiContext... combinations) {

        return new MenuFeedbackAiContext(
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(combinations));
    }

    /*
     * An eligible combination in the AI context.
     *
     * The primary pair is exposed in canonical sorted order, so the
     * lower dish ID is 12 and the higher one is 34.
     */
    private MenuCombinationAiContext createCombinationAiContext(
            String combinationId) {

        return new MenuCombinationAiContext(
                combinationId,
                com.smartmess.backend.enums.MealSession.LUNCH,
                12L,
                "Aloo Gobi",
                34L,
                "Paneer Masala",
                4L,
                9L,
                6L,
                9L,
                3.8,
                0L,
                1L,
                2L,
                3L,
                3L,
                0.82,
                com.smartmess.backend.service.intelligence.combination
                        .PerformanceClassification.CONSISTENTLY_POPULAR,
                Map.of(
                        com.smartmess.backend.enums.MealOption.FULL, 5L),
                null,
                List.of(),
                "{\"combinationKey\":\"LUNCH|12|34\"}",
                List.of(),
                List.of());
    }
}
