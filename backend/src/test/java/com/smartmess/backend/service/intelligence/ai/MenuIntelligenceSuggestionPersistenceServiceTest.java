package com.smartmess.backend.service.intelligence.ai;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.entity.Dish;
import com.smartmess.backend.entity.MenuIntelligenceAnalysisRun;
import com.smartmess.backend.entity.MenuIntelligenceCombinationSuggestion;
import com.smartmess.backend.entity.MenuIntelligenceSuggestion;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.DishCategory;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.repository.DishRepository;
import com.smartmess.backend.repository.MenuIntelligenceAnalysisRunRepository;
import com.smartmess.backend.repository.MenuIntelligenceCombinationSuggestionRepository;
import com.smartmess.backend.repository.MenuIntelligenceSuggestionRepository;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.service.intelligence.IntelligenceCategoryOutcome;
import com.smartmess.backend.service.intelligence.ai.MenuIntelligenceSuggestionPersistenceService;
import com.smartmess.backend.service.intelligence.ai.ValidatedDishSuggestion;
import com.smartmess.backend.service.intelligence.ai.ValidatedMenuFeedbackSuggestions;
import com.smartmess.backend.service.intelligence.ai.dto.OverallMealSuggestion;
import com.smartmess.backend.enums.SuggestionPriority;

@ExtendWith(MockitoExtension.class)
class MenuIntelligenceSuggestionPersistenceServiceTest {

    @Mock
    private MessRepository messRepository;

    @Mock
    private DishRepository dishRepository;

    @Mock
    private MenuIntelligenceAnalysisRunRepository analysisRunRepository;

    @Mock
    private MenuIntelligenceSuggestionRepository suggestionRepository;

    @Mock
    private MenuIntelligenceCombinationSuggestionRepository
            combinationSuggestionRepository;

    @InjectMocks
    private MenuIntelligenceSuggestionPersistenceService persistenceService;

    private Mess mess;
    private Dish dish;
    private MenuIntelligenceAnalysisRun run;

    private final Long messId = 10L;
    private final Long dishId = 20L;
    private final Long runId = 30L;

    private final LocalDate periodStart = LocalDate.of(2026, 10, 25);
    private final LocalDate periodEnd = LocalDate.of(2026, 10, 31);

    @BeforeEach
    void setUp() {
        mess = new Mess();
        mess.setMessId(messId);

        dish = new Dish();
        dish.setDishId(dishId);
        dish.setMess(mess);
        dish.setName("Paneer Masala");
        dish.setNormalizedName("paneer masala");
        dish.setCategory(DishCategory.SABJI);

        run = new MenuIntelligenceAnalysisRun();
        run.setAnalysisRunId(runId);
        run.setMess(mess);
        run.setPeriodStart(periodStart);
        run.setPeriodEnd(periodEnd);
        run.setStatus(AnalysisRunStatus.IN_PROGRESS);
        run.setStartedAt(LocalDateTime.now());
        run.setSuggestionCount(0);
    }

    @Test
    void shouldStartNewAnalysisRun() {
        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.empty());

        when(messRepository.findById(messId))
                .thenReturn(Optional.of(mess));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> {
                    MenuIntelligenceAnalysisRun saved = invocation.getArgument(0);
                    saved.setAnalysisRunId(runId);
                    return saved;
                });

        Long result = persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        assertEquals(runId, result);
        verify(analysisRunRepository).save(any(MenuIntelligenceAnalysisRun.class));
    }

    @Test
    void shouldRejectDuplicateSuccessfulRun() {
        run.setStatus(AnalysisRunStatus.SUCCESS);

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.startAnalysisRun(
                        messId, periodStart, periodEnd)
        );

        verify(messRepository, never()).findById(any());
    }

    @Test
    void shouldSaveDishSpecificSuggestion() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        when(dishRepository.findByDishIdAndMess_MessId(dishId, messId))
                .thenReturn(Optional.of(dish));

        ValidatedDishSuggestion dishSuggestion =
                new ValidatedDishSuggestion(
                        dishId,
                        "Paneer Masala",
                        "Customers report inconsistent gravy quality.",
                        "Maintain consistent gravy thickness.",
                        SuggestionPriority.HIGH
                );

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(dishSuggestion),
                        List.of(),
                        List.of()
                );

        when(suggestionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRun(
                messId, runId, suggestions);

        verify(suggestionRepository).saveAll(argThat(saved -> {
            List<?> records = (List<?>) saved;

            if (records.size() != 1) {
                return false;
            }

            MenuIntelligenceSuggestion suggestion =
                    (MenuIntelligenceSuggestion) records.get(0);

            return suggestion.getMess() == mess
                    && suggestion.getDish() == dish
                    && suggestion.getAnalysisRun() == run
                    && suggestion.getPriority() == SuggestionPriority.HIGH;
        }));

        assertEquals(AnalysisRunStatus.SUCCESS, run.getStatus());
        assertEquals(1, run.getSuggestionCount());
        assertNotNull(run.getCompletedAt());
    }

    @Test
    void shouldSaveOverallSuggestionWithoutDish() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        OverallMealSuggestion overallSuggestion =
                new OverallMealSuggestion(
                        "Customers frequently report excessive oil.",
                        "Review oil usage during meal preparation.",
                        SuggestionPriority.MEDIUM
                );

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(),
                        List.of(overallSuggestion),
                        List.of()
                );

        when(suggestionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRun(
                messId, runId, suggestions);

        verify(suggestionRepository).saveAll(argThat(saved -> {
            List<?> records = (List<?>) saved;

            if (records.size() != 1) {
                return false;
            }

            MenuIntelligenceSuggestion suggestion =
                    (MenuIntelligenceSuggestion) records.get(0);

            return suggestion.getDish() == null
                    && suggestion.getAnalysisRun() == run
                    && suggestion.getMess() == mess;
        }));

        assertEquals(AnalysisRunStatus.SUCCESS, run.getStatus());
        assertEquals(1, run.getSuggestionCount());
    }

    @Test
    void shouldCompleteRunWhenNoSuggestionsExist() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(),
                        List.of(),
                        List.of()
                );

        persistenceService.completeAnalysisRun(
                messId, runId, suggestions);

        verify(suggestionRepository).saveAll(List.of());

        assertEquals(AnalysisRunStatus.SUCCESS, run.getStatus());
        assertEquals(0, run.getSuggestionCount());
        assertNotNull(run.getCompletedAt());
    }

    @Test
    void shouldRejectDishBelongingToAnotherMess() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        when(dishRepository.findByDishIdAndMess_MessId(dishId, messId))
                .thenReturn(Optional.empty());

        ValidatedDishSuggestion dishSuggestion =
                new ValidatedDishSuggestion(
                        dishId,
                        "Paneer Masala",
                        "Observation",
                        "Recommendation",
                        SuggestionPriority.HIGH
                );

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(dishSuggestion),
                        List.of(),
                        List.of()
                );

        assertThrows(
                IllegalArgumentException.class,
                () -> persistenceService.completeAnalysisRun(
                        messId, runId, suggestions)
        );

        verify(suggestionRepository, never()).saveAll(any());
    }

    @Test
    void shouldMarkAnalysisRunFailed() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        persistenceService.markAnalysisRunFailed(messId, runId);

        assertEquals(AnalysisRunStatus.FAILED, run.getStatus());
        assertNotNull(run.getCompletedAt());

        verify(analysisRunRepository).save(run);
    }

    @Test
    void shouldRejectCompletionOfNonInProgressRun() {
        run.setStatus(AnalysisRunStatus.SUCCESS);

        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(),
                        List.of(),
                        List.of()
                );

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.completeAnalysisRun(
                        messId, runId, suggestions)
        );

        verify(suggestionRepository, never()).saveAll(any());
    }

    @Test
    void shouldRejectRunBelongingToAnotherMess() {
        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        assertThrows(
                IllegalArgumentException.class,
                () -> persistenceService.markAnalysisRunFailed(
                        999L, runId)
        );

        verify(analysisRunRepository, never()).save(any());
    }

    @Test
    void shouldReuseFailedAnalysisRun() {
        run.setStatus(AnalysisRunStatus.FAILED);
        run.setCompletedAt(LocalDateTime.now());

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Long result = persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        assertEquals(runId, result);
        assertEquals(AnalysisRunStatus.IN_PROGRESS, run.getStatus());
        assertNull(run.getCompletedAt());
        assertEquals(0, run.getSuggestionCount());
        assertNotNull(run.getStartedAt());

        verify(suggestionRepository)
                .deleteAllByAnalysisRun_AnalysisRunId(runId);

        verify(analysisRunRepository)
                .save(run);

        verify(messRepository, never()).findById(any());
    }

    @Test
    void shouldReuseInsufficientDataAnalysisRun() {

        run.setStatus(AnalysisRunStatus.INSUFFICIENT_DATA);
        run.setCompletedAt(LocalDateTime.now());

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Long result = persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        assertEquals(runId, result);
        assertEquals(AnalysisRunStatus.IN_PROGRESS, run.getStatus());
        assertNull(run.getCompletedAt());

        verify(suggestionRepository)
                .deleteAllByAnalysisRun_AnalysisRunId(runId);
    }

    @Test
    void shouldReadLegacyRunRowWithNullCategoryColumns() {

        /*
         * A run row created before per-category statuses were
         * recorded keeps null values in the category columns. Such a
         * row must remain readable and reusable without failing.
         */
        run.setStatus(AnalysisRunStatus.FAILED);

        assertNull(run.getDishIntelligenceStatus());
        assertNull(run.getDishIntelligenceSkipReason());
        assertNull(run.getOverallMealIntelligenceStatus());
        assertNull(run.getMenuCombinationIntelligenceStatus());

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Long result = persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        assertEquals(runId, result);
        assertEquals(AnalysisRunStatus.IN_PROGRESS, run.getStatus());

        /*
         * The null category statuses are preserved and never cause a
         * failure.
         */
        assertNull(run.getDishIntelligenceStatus());
        assertNull(run.getOverallMealIntelligenceStatus());
        assertNull(run.getMenuCombinationIntelligenceStatus());
    }

    @Test
    void shouldStillRejectDuplicateSuccessfulRun() {

        run.setStatus(AnalysisRunStatus.SUCCESS);

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.startAnalysisRun(
                        messId, periodStart, periodEnd)
        );

        verify(analysisRunRepository, never())
                .save(any(MenuIntelligenceAnalysisRun.class));

        verify(suggestionRepository, never())
                .deleteAllByAnalysisRun_AnalysisRunId(anyLong());
    }

    @Test
    void shouldCompleteRunAsInsufficientDataWithCategoryOutcomes() {

        run.setStatus(AnalysisRunStatus.IN_PROGRESS);

        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRunAsInsufficientData(
                messId,
                runId,
                List.of(
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.DISH,
                                "NO_ELIGIBLE_DISHES"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.OVERALL_MEAL,
                                "INSUFFICIENT_OVERALL_COMMENTS"),
                        IntelligenceCategoryOutcome.ineligible(
                                IntelligenceCategory.MENU_COMBINATION,
                                "NO_ELIGIBLE_COMBINATIONS")
                )
        );

        assertEquals(
                AnalysisRunStatus.INSUFFICIENT_DATA,
                run.getStatus()
        );

        assertEquals(
                IntelligenceCategoryStatus.INELIGIBLE,
                run.getDishIntelligenceStatus()
        );

        assertEquals(
                "NO_ELIGIBLE_DISHES",
                run.getDishIntelligenceSkipReason()
        );

        assertEquals(
                IntelligenceCategoryStatus.INELIGIBLE,
                run.getOverallMealIntelligenceStatus()
        );

        assertEquals(
                IntelligenceCategoryStatus.INELIGIBLE,
                run.getMenuCombinationIntelligenceStatus()
        );

        assertEquals(0, run.getSuggestionCount());
        assertNotNull(run.getCompletedAt());
    }

    @Test
    void shouldTreatNullCategoryStatusesAsNotEvaluated() {

        run.setStatus(AnalysisRunStatus.IN_PROGRESS);

        /*
         * Runs created before per-category statuses were recorded keep
         * a null status. A null must be read as NOT_EVALUATED and must
         * never fail.
         */
        assertNull(run.getDishIntelligenceStatus());
        assertNull(run.getOverallMealIntelligenceStatus());
        assertNull(run.getMenuCombinationIntelligenceStatus());

        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRunAsInsufficientData(
                messId,
                runId,
                List.of()
        );

        assertEquals(
                AnalysisRunStatus.INSUFFICIENT_DATA,
                run.getStatus()
        );

        assertNull(run.getDishIntelligenceStatus());
        assertNull(run.getOverallMealIntelligenceStatus());
        assertNull(run.getMenuCombinationIntelligenceStatus());
    }

    @Test
    void shouldPersistCombinationSuggestionsWithTheSnapshot() {

        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        ValidatedMenuCombinationSuggestion combinationSuggestion =
                new ValidatedMenuCombinationSuggestion(
                        "LUNCH|12|34",
                        com.smartmess.backend.enums.MealSession.LUNCH,
                        12L,
                        "Aloo Gobi",
                        34L,
                        "Paneer Masala",
                        "{\"combinationKey\":\"LUNCH|12|34\"}",
                        "The combination performs consistently well.",
                        "Keep this combination in rotation.",
                        SuggestionPriority.HIGH
                );

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(),
                        List.of(),
                        List.of(combinationSuggestion)
                );

        when(combinationSuggestionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRun(
                messId,
                runId,
                suggestions);

        verify(combinationSuggestionRepository).saveAll(argThat(saved -> {
            List<?> records = (List<?>) saved;

            if (records.size() != 1) {
                return false;
            }

            MenuIntelligenceCombinationSuggestion entity =
                    (MenuIntelligenceCombinationSuggestion) records.get(0);

            return entity.getMess() == mess
                    && entity.getAnalysisRun() == run
                    && "LUNCH|12|34".equals(
                            entity.getCombinationSignature())
                    && entity.getMealSession()
                            == com.smartmess.backend.enums.MealSession.LUNCH
                    && Long.valueOf(12L).equals(entity.getSabjiOneDishId())
                    && "Aloo Gobi".equals(entity.getSabjiOneDishName())
                    && Long.valueOf(34L).equals(entity.getSabjiTwoDishId())
                    && "Paneer Masala".equals(
                            entity.getSabjiTwoDishName())
                    && "{\"combinationKey\":\"LUNCH|12|34\"}".equals(
                            entity.getDishSnapshot())
                    && entity.getPriority() == SuggestionPriority.HIGH
                    && entity.getPeriodStart().equals(periodStart)
                    && entity.getPeriodEnd().equals(periodEnd);
        }));

        assertEquals(AnalysisRunStatus.SUCCESS, run.getStatus());

        /*
         * The suggestion count reports every suggestion of the run.
         */
        assertEquals(1, run.getSuggestionCount());
        assertNotNull(run.getCompletedAt());
    }

    @Test
    void shouldCountDishOverallAndCombinationSuggestionsTogether() {

        when(analysisRunRepository.findById(runId))
                .thenReturn(Optional.of(run));

        Dish dish = new Dish();
        dish.setDishId(20L);
        dish.setMess(mess);

        when(dishRepository.findByDishIdAndMess_MessId(20L, messId))
                .thenReturn(Optional.of(dish));

        ValidatedMenuFeedbackSuggestions suggestions =
                new ValidatedMenuFeedbackSuggestions(
                        List.of(new ValidatedDishSuggestion(
                                20L,
                                "Paneer Masala",
                                "Too oily",
                                "Reduce oil",
                                SuggestionPriority.HIGH)),
                        List.of(new OverallMealSuggestion(
                                "The meal was light",
                                "Balance the portions",
                                SuggestionPriority.MEDIUM)),
                        List.of(new ValidatedMenuCombinationSuggestion(
                                "LUNCH|12|34",
                                com.smartmess.backend.enums.MealSession.LUNCH,
                                12L,
                                "Aloo Gobi",
                                34L,
                                "Paneer Masala",
                                "{}",
                                "Consistent performance",
                                "Keep in rotation",
                                SuggestionPriority.LOW))
                );

        when(suggestionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(combinationSuggestionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.completeAnalysisRun(
                messId,
                runId,
                suggestions);

        assertEquals(3, run.getSuggestionCount());
    }

    @Test
    void shouldDeleteStaleCombinationSuggestionsWhenARunIsReused() {

        run.setStatus(AnalysisRunStatus.INSUFFICIENT_DATA);
        run.setCompletedAt(LocalDateTime.now());

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        verify(combinationSuggestionRepository)
                .deleteAllByAnalysisRun_AnalysisRunId(runId);
    }

    @Test
    void shouldDeleteStaleCombinationSuggestionsWhenAFailedRunIsReused() {

        run.setStatus(AnalysisRunStatus.FAILED);
        run.setCompletedAt(LocalDateTime.now());

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        when(analysisRunRepository.save(any(MenuIntelligenceAnalysisRun.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        persistenceService.startAnalysisRun(
                messId, periodStart, periodEnd);

        verify(combinationSuggestionRepository)
                .deleteAllByAnalysisRun_AnalysisRunId(runId);
    }

    @Test
    void shouldNotDeleteCombinationSuggestionsForASuccessfulRun() {

        run.setStatus(AnalysisRunStatus.SUCCESS);

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.startAnalysisRun(
                        messId, periodStart, periodEnd)
        );

        verify(combinationSuggestionRepository, never())
                .deleteAllByAnalysisRun_AnalysisRunId(anyLong());
    }

    @Test
    void shouldRejectDuplicateInProgressRun() {
        run.setStatus(AnalysisRunStatus.IN_PROGRESS);

        when(analysisRunRepository.findByMessAndPeriodForUpdate(
                messId, periodStart, periodEnd))
                .thenReturn(Optional.of(run));

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.startAnalysisRun(
                        messId, periodStart, periodEnd)
        );

        verify(analysisRunRepository, never())
                .save(any(MenuIntelligenceAnalysisRun.class));

        verify(suggestionRepository, never())
                .deleteAllByAnalysisRun_AnalysisRunId(anyLong());

        verify(messRepository, never()).findById(any());
    }
}