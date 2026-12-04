package com.smartmess.backend.service.intelligence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.repository.DishFeedbackRatingRepository;
import com.smartmess.backend.repository.MealFeedbackRepository;
import com.smartmess.backend.repository.projection.CombinationCommentProjection;
import com.smartmess.backend.repository.projection.CombinationObservationProjection;
import com.smartmess.backend.repository.projection.DishFeedbackObservationProjection;
import com.smartmess.backend.service.intelligence.combination.CombinationComment;
import com.smartmess.backend.service.intelligence.combination.CombinationObservation;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationCalculator;
import com.smartmess.backend.service.intelligence.combination.MenuCombinationSummary;

@ExtendWith(MockitoExtension.class)
class MenuIntelligenceContextBuilderTest {

    @Mock
    private DishFeedbackRatingRepository dishFeedbackRatingRepository;

    @Mock
    private MealFeedbackRepository mealFeedbackRepository;

    @Mock
    private DishIntelligenceCalculator dishIntelligenceCalculator;

    @Mock
    private FeedbackCommentProcessor feedbackCommentProcessor;

    @Mock
    private MenuCombinationCalculator menuCombinationCalculator;

    private MenuIntelligenceContextBuilder builder;

    private static final Long MESS_ID = 1L;

    private static final LocalDate CURRENT_START =
            LocalDate.of(2026, 11, 26);

    private static final LocalDate CURRENT_END =
            LocalDate.of(2026, 12, 2);

    private static final LocalDate PREVIOUS_START =
            LocalDate.of(2026, 11, 19);

    private static final LocalDate PREVIOUS_END =
            LocalDate.of(2026, 11, 25);

    @BeforeEach
    void setUp() {
        builder = new MenuIntelligenceContextBuilder(
                dishFeedbackRatingRepository,
                mealFeedbackRepository,
                dishIntelligenceCalculator,
                feedbackCommentProcessor,
                menuCombinationCalculator
        );
    }

    @Test
    void shouldCalculateTheCombinationEvidenceOnceForTheCurrentPeriod() {

        stubBaseQueries();

        CombinationObservationProjection projection =
                combinationObservation();

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of(projection));

        when(mealFeedbackRepository.getCombinationComments(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of());

        MenuCombinationSummary summary = org.mockito.Mockito.mock(
                MenuCombinationSummary.class);

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of(summary));

        MenuIntelligenceContext context = builder.buildWithComparison(
                MESS_ID,
                CURRENT_START,
                CURRENT_END,
                PREVIOUS_START,
                PREVIOUS_END
        );

        /*
         * The calculator is called exactly once, so the same summaries
         * are shared with the eligibility evaluation and the AI
         * context.
         */
        verify(menuCombinationCalculator, org.mockito.Mockito.times(1))
                .calculate(
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyList());

        assertEquals(1, context.combinations().size());
    }

    @Test
    void shouldReadTheCombinationEvidenceFromTheAnalysisPeriod() {

        stubBaseQueries();

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of());

        when(mealFeedbackRepository.getCombinationComments(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of());

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of());

        builder.buildWithComparison(
                MESS_ID,
                CURRENT_START,
                CURRENT_END,
                PREVIOUS_START,
                PREVIOUS_END
        );

        verify(dishFeedbackRatingRepository).getCombinationObservations(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        );

        verify(mealFeedbackRepository).getCombinationComments(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        );
    }

    @Test
    void shouldMapTheProjectionsIntoTheCombinationObservations() {

        stubBaseQueries();

        when(dishFeedbackRatingRepository.getCombinationObservations(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of(combinationObservation()));

        when(mealFeedbackRepository.getCombinationComments(
                MESS_ID,
                CURRENT_START,
                CURRENT_END
        )).thenReturn(List.of());

        when(menuCombinationCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of());

        builder.buildWithComparison(
                MESS_ID,
                CURRENT_START,
                CURRENT_END,
                PREVIOUS_START,
                PREVIOUS_END
        );

        org.mockito.ArgumentCaptor<List<CombinationObservation>> captor =
                org.mockito.ArgumentCaptor.forClass(List.class);

        verify(menuCombinationCalculator).calculate(
                captor.capture(),
                org.mockito.ArgumentMatchers.anyList());

        CombinationObservation observation = captor.getValue().get(0);

        assertEquals(500L, observation.mealFeedbackId());
        assertEquals(700L, observation.menuId());
        assertEquals(MealSession.LUNCH, observation.mealSession());
        assertEquals(900L, observation.customerId());
        assertEquals(MealOption.FULL, observation.mealOption());
        assertEquals(12L, observation.dishId());
        assertEquals(4, observation.rating());
        assertEquals(12L, observation.sabjiOneDishId());
        assertEquals(34L, observation.sabjiTwoDishId());

        assertTrue(observation.hasCompleteSabjiPair());
        assertEquals("LUNCH|12|34", observation.combinationKey());
    }

    @Test
    void shouldNotCalculateCombinationsForTheDisplayContext() {

        when(dishFeedbackRatingRepository.getDishFeedbackObservations(MESS_ID))
                .thenReturn(List.of());

        when(dishIntelligenceCalculator.calculate(
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of());

        when(mealFeedbackRepository.getOverallMealComments(MESS_ID))
                .thenReturn(List.of());

        when(feedbackCommentProcessor.process(
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of());

        when(mealFeedbackRepository.getOverallMealFeedbackObservations(MESS_ID))
                .thenReturn(List.of());

        MenuIntelligenceContext context = builder.build(MESS_ID);

        assertTrue(context.combinations().isEmpty());

        verifyNoInteractions(menuCombinationCalculator);
    }

    private void stubBaseQueries() {

        when(dishFeedbackRatingRepository.getDishFeedbackObservations(MESS_ID))
                .thenReturn(List.of());

        when(dishIntelligenceCalculator.calculateWithComparison(
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        )).thenReturn(List.of());

        when(mealFeedbackRepository.getOverallMealComments(MESS_ID))
                .thenReturn(List.of());

        when(feedbackCommentProcessor.process(
                org.mockito.ArgumentMatchers.anyList()
        )).thenReturn(List.of());

        when(mealFeedbackRepository.getOverallMealFeedbackObservations(MESS_ID))
                .thenReturn(List.of());
    }

    private CombinationObservationProjection combinationObservation() {

        return new CombinationObservationProjection() {

            @Override
            public Long getMealFeedbackId() {
                return 500L;
            }

            @Override
            public Long getMenuId() {
                return 700L;
            }

            @Override
            public LocalDate getMenuDate() {
                return CURRENT_START;
            }

            @Override
            public MealSession getMealSession() {
                return MealSession.LUNCH;
            }

            @Override
            public Long getCustomerId() {
                return 900L;
            }

            @Override
            public MealOption getMealOption() {
                return MealOption.FULL;
            }

            @Override
            public Long getDishId() {
                return 12L;
            }

            @Override
            public String getDishName() {
                return "Aloo Gobi";
            }

            @Override
            public Integer getRating() {
                return 4;
            }

            @Override
            public Long getSabjiOneDishId() {
                return 12L;
            }

            @Override
            public String getSabjiOneDishName() {
                return "Aloo Gobi";
            }

            @Override
            public Long getSabjiTwoDishId() {
                return 34L;
            }

            @Override
            public String getSabjiTwoDishName() {
                return "Paneer Masala";
            }

            @Override
            public Long getDalDishId() {
                return 50L;
            }

            @Override
            public String getDalDishName() {
                return "Dal Fry";
            }

            @Override
            public Long getRiceDishId() {
                return 60L;
            }

            @Override
            public String getRiceDishName() {
                return "Jeera Rice";
            }

            @Override
            public Long getSweetDishId() {
                return null;
            }

            @Override
            public String getSweetDishName() {
                return null;
            }
        };
    }
}
