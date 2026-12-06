package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.intelligence.FeedbackCommentProcessor;
import com.smartmess.backend.service.intelligence.FeedbackCommentSanitizer;

class MenuCombinationCalculatorTest {

    private MenuCombinationCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new MenuCombinationCalculator(
                new FeedbackCommentSanitizer(),
                new FeedbackCommentProcessor()
        );
    }

    /* ============================================================
     * Combination identity
     * ============================================================ */

    @Test
    void shouldIgnoreMenusWithMissingSabjiSlot() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", null, null),
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<MenuCombinationSummary> summaries =
                calculator.calculate(observations, List.of());

        assertEquals(1, summaries.size());
        assertEquals("LUNCH|11|12", summaries.get(0).combinationKey());
    }

    @Test
    void shouldExcludeMenuWhenSecondSabjiIsEmpty() {

        CombinationObservation singleSabji = observation(
                1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                4, 11L, "Aloo Matar", null, null);

        List<MenuCombinationSummary> summaries =
                calculator.calculate(List.of(singleSabji), List.of());

        assertTrue(summaries.isEmpty());
    }

    @Test
    void shouldTreatSwappedSabjiOrderAsSameCombination() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(3L, 101L, MealSession.LUNCH, 2L, 12L, "Paneer Masala",
                        5, 12L, "Paneer Masala", 11L, "Aloo Matar")
        );

        List<MenuCombinationSummary> summaries =
                calculator.calculate(observations, List.of());

        assertEquals(1, summaries.size());
        assertEquals("LUNCH|11|12", summaries.get(0).combinationKey());
        assertEquals(2, summaries.get(0).menuOccurrences());
        assertEquals(3, summaries.get(0).feedbackSubmissions());
    }

    @Test
    void shouldSeparateLunchAndDinnerCombinations() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 101L, MealSession.DINNER, 1L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<MenuCombinationSummary> summaries =
                calculator.calculate(observations, List.of());

        assertEquals(2, summaries.size());

        /*
         * Summaries are ordered by meal session, and the MealSession
         * enum declares LUNCH before DINNER.
         */
        assertEquals(MealSession.LUNCH, summaries.get(0).mealSession());
        assertEquals(MealSession.DINNER, summaries.get(1).mealSession());
        assertEquals("LUNCH|11|12", summaries.get(0).combinationKey());
        assertEquals("DINNER|11|12", summaries.get(1).combinationKey());
    }

    /* ============================================================
     * Distinct counting
     * ============================================================ */

    @Test
    void shouldCountDistinctMenuOccurrences() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 100L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(3L, 100L, MealSession.LUNCH, 3L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(1, summary.menuOccurrences());
        assertEquals(3, summary.feedbackSubmissions());
        assertEquals(3, summary.distinctCustomers());
    }

    @Test
    void shouldCountDistinctFeedbackSubmissionsNotObservationRows() {

        /*
         * One menu, three feedback submissions, two Sabji dishes each
         * producing a rating row. That is six observation rows, which
         * must never be counted as six feedback submissions.
         */
        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 100L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 100L, MealSession.LUNCH, 2L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(3L, 100L, MealSession.LUNCH, 3L, 11L, "Aloo Matar",
                        3, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(3L, 100L, MealSession.LUNCH, 3L, 12L, "Paneer Masala",
                        3, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(1, summary.menuOccurrences());
        assertEquals(3, summary.feedbackSubmissions());
        assertEquals(3, summary.distinctCustomers());
        assertEquals(3, summary.derivedRatingCount());
    }

    @Test
    void shouldCountDistinctCustomers() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 7L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 101L, MealSession.LUNCH, 7L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(3L, 102L, MealSession.LUNCH, 8L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(3, summary.feedbackSubmissions());
        assertEquals(2, summary.distinctCustomers());
    }

    /* ============================================================
     * Derived ratings and distribution
     * ============================================================ */

    @Test
    void shouldDeriveRatingFromTwoSabjiRatings() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(1, summary.derivedRatingCount());
        assertEquals(4.5, summary.derivedAverageRating(), 0.001);
        assertEquals(1, summary.fiveStarCount());
    }

    @Test
    void shouldExcludeFeedbackMissingOneSabjiRating() {

        /*
         * The first submission rates both Sabji dishes and produces a
         * derived rating. The second submission rates only Sabji One,
         * so it cannot produce a derived combination rating.
         */
        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(1, summary.derivedRatingCount());
        assertEquals(2, summary.feedbackSubmissions());
        assertEquals(4.5, summary.derivedAverageRating(), 0.001);
    }

    @Test
    void shouldComputeDerivedRatingDistributionWithExhaustiveBuckets() {

        List<Double> derived = List.of(
                1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0, 4.5, 5.0
        );

        MenuCombinationSummary summary = summaryForDerivedRatings(derived);

        assertEquals(1, summary.oneStarCount());
        assertEquals(2, summary.twoStarCount());
        assertEquals(2, summary.threeStarCount());
        assertEquals(2, summary.fourStarCount());
        assertEquals(2, summary.fiveStarCount());

        long bucketTotal = summary.oneStarCount()
                + summary.twoStarCount()
                + summary.threeStarCount()
                + summary.fourStarCount()
                + summary.fiveStarCount();

        assertEquals(
                summary.derivedRatingCount(),
                bucketTotal,
                "The five distribution buckets must be mutually "
                        + "exclusive and exhaustive."
        );
    }

    @Test
    void shouldPlaceDerivedRatingsInCorrectBucketAtBoundaries() {

        assertEquals(1, summaryForDerivedRatings(List.of(1.0)).oneStarCount());
        assertEquals(1, summaryForDerivedRatings(List.of(1.5)).twoStarCount());
        assertEquals(1, summaryForDerivedRatings(List.of(2.5)).threeStarCount());
        assertEquals(1, summaryForDerivedRatings(List.of(3.5)).fourStarCount());
        assertEquals(1, summaryForDerivedRatings(List.of(4.5)).fiveStarCount());
    }

    @Test
    void shouldKeepBucketTotalEqualToDerivedRatingCountForRandomInput() {

        List<Double> derived = new ArrayList<>();

        for (int i = 1; i <= 5; i++) {

            for (int j = 0; j <= 10; j++) {

                derived.add(i + (j / 10.0));
            }
        }

        MenuCombinationSummary summary = summaryForDerivedRatings(derived);

        long bucketTotal = summary.oneStarCount()
                + summary.twoStarCount()
                + summary.threeStarCount()
                + summary.fourStarCount()
                + summary.fiveStarCount();

        assertEquals(summary.derivedRatingCount(), bucketTotal);
    }

    /* ============================================================
     * Consistency and classification
     * ============================================================ */

    @Test
    void shouldReportNullConsistencyForSingleSample() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(4.0));

        assertNull(summary.consistencyScore());
        assertNull(summary.performanceClassification());
    }

    @Test
    void shouldReportMaximumConsistencyForIdenticalRatings() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(4.5, 4.5, 4.5));

        assertEquals(1.0, summary.consistencyScore(), 0.0001);
        assertEquals(
                PerformanceClassification.CONSISTENTLY_POPULAR,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldReportZeroConsistencyForMaximumSpread() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(1.0, 5.0));

        assertEquals(0.0, summary.consistencyScore(), 0.0001);
        assertEquals(
                PerformanceClassification.MIXED_OR_INCONCLUSIVE,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldClassifyConsistentlyPopular() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(4.0, 4.5, 5.0));

        assertEquals(
                PerformanceClassification.CONSISTENTLY_POPULAR,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldClassifyConsistentlyPoor() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(1.5, 2.0, 2.5));

        assertEquals(
                PerformanceClassification.CONSISTENTLY_POOR,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldClassifyGenerallyPopularButInconsistent() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(2.5, 5.0, 5.0));

        assertEquals(
                PerformanceClassification.GENERALLY_POPULAR_BUT_INCONSISTENT,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldClassifyMixedOrInconclusive() {

        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(3.0, 4.0, 3.5));

        assertEquals(
                PerformanceClassification.MIXED_OR_INCONCLUSIVE,
                summary.performanceClassification()
        );
    }

    @Test
    void shouldUsePopulationStandardDeviation() {

        /*
         * Population standard deviation of [1, 5] is 2.0, which is the
         * theoretical maximum spread, so the consistency score is 0.
         * A sample standard deviation would produce a different value.
         */
        MenuCombinationSummary summary =
                summaryForDerivedRatings(List.of(1.0, 5.0));

        assertEquals(0.0, summary.consistencyScore(), 0.0001);
    }

    /* ============================================================
     * Comment attribution
     * ============================================================ */

    @Test
    void shouldAttributeOverallCommentsToCombination() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationComment> comments = List.of(
                new CombinationComment(
                        1L, 100L, MealSession.LUNCH, 1L, null,
                        "The whole meal felt light")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, comments).get(0);

        assertEquals(1, summary.overallComments().size());
        assertEquals(
                "The whole meal felt light",
                summary.overallComments().get(0).text()
        );
        assertTrue(summary.pairDishComments().isEmpty());
    }

    @Test
    void shouldAttributeDishCommentsOnlyWhenDishIsInPair() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationComment> comments = List.of(
                new CombinationComment(
                        1L, 100L, MealSession.LUNCH, 1L, 12L,
                        "Paneer was oily"),
                new CombinationComment(
                        2L, 100L, MealSession.LUNCH, 1L, 55L,
                        "Dal was too salty")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, comments).get(0);

        assertEquals(1, summary.pairDishComments().size());
        assertEquals(
                "Paneer was oily",
                summary.pairDishComments().get(0).text()
        );
        assertTrue(summary.overallComments().isEmpty());
    }

    @Test
    void shouldDeduplicateCommentsByMealFeedbackId() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationComment> comments = List.of(
                new CombinationComment(
                        1L, 100L, MealSession.LUNCH, 1L, null,
                        "Repeated comment"),
                new CombinationComment(
                        1L, 100L, MealSession.LUNCH, 1L, null,
                        "Repeated comment")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, comments).get(0);

        assertEquals(1, summary.overallComments().size());
        assertEquals(1, summary.overallComments().get(0).occurrences());
    }

    @Test
    void shouldIgnoreCommentFromMenuOutsideCombination() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationComment> comments = List.of(
                new CombinationComment(
                        9L, 999L, MealSession.LUNCH, 1L, null,
                        "Comment from a different menu")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, comments).get(0);

        assertTrue(summary.overallComments().isEmpty());
    }

    @Test
    void shouldSanitizeCommentsInCombinationContext() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationComment> comments = List.of(
                new CombinationComment(
                        1L, 100L, MealSession.LUNCH, 1L, null,
                        "Call me on 9876543210 or a@b.com")
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, comments).get(0);

        String text = summary.overallComments().get(0).text();

        assertTrue(text.contains("[EMAIL]"));
        assertTrue(text.contains("[PHONE]"));
        assertTrue(!text.contains("9876543210"));
    }

    /* ============================================================
     * Supporting variations and MealOption
     * ============================================================ */

    @Test
    void shouldReportSupportingVariationOnlyAtTwoOccurrences() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", 66L, "Jeera Rice", null, null),
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", 66L, "Jeera Rice", null, null)
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(2, summary.supportingDishVariations().size());
        assertEquals("DAL", summary.supportingDishVariations()
                .get(0).slot());
        assertEquals(55L, summary.supportingDishVariations()
                .get(0).dishId());
        assertEquals(2, summary.supportingDishVariations()
                .get(0).menuOccurrences());
    }

    @Test
    void shouldOmitSupportingVariationWithOneOccurrence() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", 66L, "Jeera Rice", 77L, "Kheer"),
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", 66L, "Jeera Rice", null, null)
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(2, summary.supportingDishVariations().size());
        assertTrue(
                summary.supportingDishVariations().stream()
                        .noneMatch(variation ->
                                variation.dishId().equals(77L)),
                "A supporting dish served in only one menu instance "
                        + "must not be reported."
        );
    }

    @Test
    void shouldCountSupportingVariationByDistinctMenuNotObservationRow() {

        /*
         * One menu produces one observation row per rated dish. A Dal
         * served in that single menu must still be reported as a
         * single occurrence and therefore omitted, because the
         * minimum supporting variation evidence is two distinct menu
         * instances.
         */
        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", null, null, null, null),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", null, null, null, null),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", null, null, null, null)
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(1, summary.menuOccurrences());
        assertTrue(
                summary.supportingDishVariations().isEmpty(),
                "A supporting dish served in one menu instance must not "
                        + "be reported, even when that menu produced "
                        + "several observation rows."
        );
    }

    @Test
    void shouldNotLetSupportingVariationAffectPrimaryMetrics() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", null, null, null, null),
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        55L, "Dal Tadka", null, null, null, null),
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        56L, "Dal Fry", null, null, null, null),
                observation(2L, 101L, MealSession.LUNCH, 2L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala",
                        56L, "Dal Fry", null, null, null, null)
        );

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertEquals(2, summary.menuOccurrences());
        assertEquals(2, summary.feedbackSubmissions());
        assertEquals(2, summary.derivedRatingCount());
        assertTrue(summary.supportingDishVariations().isEmpty());
    }

    @Test
    void shouldRecordMealOptionBreakdownWithoutSplitting() {

        List<CombinationObservation> observations = List.of(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala")
        );

        List<CombinationObservation> withOptions = new ArrayList<>();

        for (CombinationObservation observation : observations) {

            withOptions.add(
                    new CombinationObservation(
                            observation.mealFeedbackId(),
                            observation.menuId(),
                            observation.mealSession(),
                            observation.customerId(),
                            MealOption.HALF,
                            observation.dishId(),
                            observation.rating(),
                            observation.sabjiOneDishId(),
                            observation.sabjiOneDishName(),
                            observation.sabjiTwoDishId(),
                            observation.sabjiTwoDishName(),
                            observation.dalDishId(),
                            observation.dalDishName(),
                            observation.riceDishId(),
                            observation.riceDishName(),
                            observation.sweetDishId(),
                            observation.sweetDishName()
                    )
            );
        }

        List<MenuCombinationSummary> summaries =
                calculator.calculate(withOptions, List.of());

        assertEquals(1, summaries.size());
        assertEquals(2, summaries.get(0).mealOptionBreakdown()
                .get(MealOption.HALF));
        assertNull(summaries.get(0).mealOptionBreakdown()
                .get(MealOption.FULL));
    }

    @Test
    void shouldCalculateMealOptionAverageDifferenceWhenBothEvidenced() {

        List<CombinationObservation> observations = new ArrayList<>();

        observations.add(withMealOption(
                observation(1L, 100L, MealSession.LUNCH, 1L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.HALF));
        observations.add(withMealOption(
                observation(1L, 100L, MealSession.LUNCH, 1L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.HALF));
        observations.add(withMealOption(
                observation(2L, 101L, MealSession.LUNCH, 2L, 11L, "Aloo Matar",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.HALF));
        observations.add(withMealOption(
                observation(2L, 101L, MealSession.LUNCH, 2L, 12L, "Paneer Masala",
                        4, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.HALF));
        observations.add(withMealOption(
                observation(3L, 102L, MealSession.LUNCH, 3L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.FULL));
        observations.add(withMealOption(
                observation(3L, 102L, MealSession.LUNCH, 3L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.FULL));
        observations.add(withMealOption(
                observation(4L, 103L, MealSession.LUNCH, 4L, 11L, "Aloo Matar",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.FULL));
        observations.add(withMealOption(
                observation(4L, 103L, MealSession.LUNCH, 4L, 12L, "Paneer Masala",
                        5, 11L, "Aloo Matar", 12L, "Paneer Masala"),
                MealOption.FULL));

        MenuCombinationSummary summary =
                calculator.calculate(observations, List.of()).get(0);

        assertNotNull(summary.mealOptionAverageDifference());
        assertEquals(
                -1.0,
                summary.mealOptionAverageDifference(),
                0.001
        );
    }

    /* ============================================================
     * Helpers
     * ============================================================ */

    /**
     * Builds a summary whose derived ratings are exactly the
     * supplied values, so the distribution and consistency logic can
     * be verified in isolation.
     */
    private MenuCombinationSummary summaryForDerivedRatings(
            List<Double> derivedRatings) {

        List<CombinationObservation> observations = new ArrayList<>();

        long menuId = 100L;
        long feedbackId = 1L;
        long customerId = 1L;

        for (Double derived : derivedRatings) {

            /*
             * Every derived value is a multiple of 0.5, so it can be
             * produced by a pair of integer Sabji ratings.
             */
            int sabjiOne = (int) Math.ceil(derived);
            int sabjiTwo = (int) Math.floor(derived);

            if (sabjiOne < 1) {
                sabjiOne = 1;
            }

            if (sabjiTwo < 1) {
                sabjiTwo = 1;
            }

            if (sabjiOne > 5) {
                sabjiOne = 5;
            }

            if (sabjiTwo > 5) {
                sabjiTwo = 5;
            }

            observations.add(observation(
                    feedbackId, menuId, MealSession.LUNCH, customerId,
                    11L, "Aloo Matar", sabjiOne,
                    11L, "Aloo Matar", 12L, "Paneer Masala"));
            observations.add(observation(
                    feedbackId, menuId, MealSession.LUNCH, customerId,
                    12L, "Paneer Masala", sabjiTwo,
                    11L, "Aloo Matar", 12L, "Paneer Masala"));

            feedbackId++;
            customerId++;
            menuId++;
        }

        return calculator.calculate(observations, List.of()).get(0);
    }

    private CombinationObservation withMealOption(
            CombinationObservation observation,
            MealOption mealOption) {

        return new CombinationObservation(
                observation.mealFeedbackId(),
                observation.menuId(),
                observation.mealSession(),
                observation.customerId(),
                mealOption,
                observation.dishId(),
                observation.rating(),
                observation.sabjiOneDishId(),
                observation.sabjiOneDishName(),
                observation.sabjiTwoDishId(),
                observation.sabjiTwoDishName(),
                observation.dalDishId(),
                observation.dalDishName(),
                observation.riceDishId(),
                observation.riceDishName(),
                observation.sweetDishId(),
                observation.sweetDishName()
        );
    }

    private CombinationObservation observation(
            Long mealFeedbackId,
            Long menuId,
            MealSession mealSession,
            Long customerId,
            Long dishId,
            String dishName,
            Integer rating,
            Long sabjiOneDishId,
            String sabjiOneDishName,
            Long sabjiTwoDishId,
            String sabjiTwoDishName) {

        return new CombinationObservation(
                mealFeedbackId,
                menuId,
                mealSession,
                customerId,
                null,
                dishId,
                rating,
                sabjiOneDishId,
                sabjiOneDishName,
                sabjiTwoDishId,
                sabjiTwoDishName,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private CombinationObservation observation(
            Long mealFeedbackId,
            Long menuId,
            MealSession mealSession,
            Long customerId,
            Long dishId,
            String dishName,
            Integer rating,
            Long sabjiOneDishId,
            String sabjiOneDishName,
            Long sabjiTwoDishId,
            String sabjiTwoDishName,
            Long dalDishId,
            String dalDishName,
            Long riceDishId,
            String riceDishName,
            Long sweetDishId,
            String sweetDishName) {

        return new CombinationObservation(
                mealFeedbackId,
                menuId,
                mealSession,
                customerId,
                null,
                dishId,
                rating,
                sabjiOneDishId,
                sabjiOneDishName,
                sabjiTwoDishId,
                sabjiTwoDishName,
                dalDishId,
                dalDishName,
                riceDishId,
                riceDishName,
                sweetDishId,
                sweetDishName
        );
    }
}
