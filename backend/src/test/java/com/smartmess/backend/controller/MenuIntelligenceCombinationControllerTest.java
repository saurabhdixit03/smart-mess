package com.smartmess.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.smartmess.backend.config.SecurityConfig;
import com.smartmess.backend.dto.response.ai.MenuCombinationCommentResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationComparisonResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationHistoryResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationMealOptionResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationStatisticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceCategoryStatusResponse;
import com.smartmess.backend.enums.AnalysisRunStatus;
import com.smartmess.backend.enums.IntelligenceCategory;
import com.smartmess.backend.enums.IntelligenceCategoryStatus;
import com.smartmess.backend.enums.MealOption;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.enums.SuggestionPriority;
import com.smartmess.backend.security.JwtAuthenticationFilter;
import com.smartmess.backend.security.SecurityExceptionHandler;
import com.smartmess.backend.service.MenuIntelligenceService;
import com.smartmess.backend.service.intelligence.ai.MenuIntelligenceTriggerService;
import com.smartmess.backend.service.intelligence.combination.PerformanceClassification;

/**
 * Tests the owner endpoints of the menu combination intelligence.
 *
 * <p>This is a separate test class from MenuIntelligenceControllerTest
 * because that class is affected by a pre-existing failure, which is
 * tracked separately and is deliberately not fixed here.
 */
@WebMvcTest(MenuIntelligenceController.class)
@Import(SecurityConfig.class)
@AutoConfigureMockMvc(addFilters = false)
class MenuIntelligenceCombinationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private MenuIntelligenceService menuIntelligenceService;

    @MockBean
    private MenuIntelligenceTriggerService menuIntelligenceTriggerService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private AuthenticationProvider authenticationProvider;

    @MockBean
    private SecurityExceptionHandler securityExceptionHandler;

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnCombinationSuggestionsForOwner() throws Exception {

        MenuCombinationSuggestionResponse suggestion =
                new MenuCombinationSuggestionResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
                        12L,
                        "Aloo Gobi",
                        34L,
                        "Paneer Masala",
                        new MenuCombinationSuggestionResponse.OriginalSlotRoles(
                                new MenuCombinationSuggestionResponse.SlotDish(
                                        34L,
                                        "Paneer Masala"),
                                new MenuCombinationSuggestionResponse.SlotDish(
                                        12L,
                                        "Aloo Gobi")),
                        "The combination performs consistently well.",
                        "Keep this combination in rotation.",
                        SuggestionPriority.HIGH,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        "{\"combinationKey\":\"LUNCH|12|34\"}"
                );

        when(menuIntelligenceService.getCombinationSuggestions(null))
                .thenReturn(List.of(suggestion));

        mockMvc.perform(get("/api/menu-intelligence/combinations")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].combinationSignature")
                        .value("LUNCH|12|34"))
                .andExpect(jsonPath("$[0].mealSession").value("LUNCH"))
                .andExpect(jsonPath("$[0].sabjiOneDishId").value(12))
                .andExpect(jsonPath("$[0].sabjiOneDishName")
                        .value("Aloo Gobi"))
                .andExpect(jsonPath("$[0].sabjiTwoDishId").value(34))
                .andExpect(jsonPath("$[0].sabjiTwoDishName")
                        .value("Paneer Masala"))
                .andExpect(jsonPath("$[0].originalSlots.sabjiOne.dishId")
                        .value(34))
                .andExpect(jsonPath("$[0].priority").value("HIGH"))
                .andExpect(jsonPath("$[0].periodStart").value("2026-11-26"))
                .andExpect(jsonPath("$[0].periodEnd").value("2026-12-02"));

        verify(menuIntelligenceService).getCombinationSuggestions(null);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldFilterCombinationSuggestionsByMealSession() throws Exception {

        when(menuIntelligenceService.getCombinationSuggestions(
                MealSession.DINNER))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/menu-intelligence/combinations")
                        .param("mealSession", "DINNER")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(menuIntelligenceService)
                .getCombinationSuggestions(MealSession.DINNER);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnCombinationStatisticsForOwner() throws Exception {

        MenuCombinationStatisticsResponse statistics =
                new MenuCombinationStatisticsResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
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
                        PerformanceClassification.CONSISTENTLY_POPULAR,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        null
                );

        when(menuIntelligenceService.getCombinationStatistics(
                null, 6))
                .thenReturn(List.of(statistics));

        mockMvc.perform(get("/api/menu-intelligence/combinations/statistics")
                        .param("months", "6")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].combinationSignature")
                        .value("LUNCH|12|34"))
                .andExpect(jsonPath("$[0].menuOccurrences").value(4))
                .andExpect(jsonPath("$[0].feedbackSubmissions").value(9))
                .andExpect(jsonPath("$[0].distinctCustomers").value(6))
                .andExpect(jsonPath("$[0].derivedAverageRating").value(3.8))
                .andExpect(jsonPath("$[0].performanceClassification")
                        .value("CONSISTENTLY_POPULAR"));

        verify(menuIntelligenceService)
                .getCombinationStatistics(null, 6);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnCombinationHistoryForOwner() throws Exception {

        MenuCombinationHistoryResponse history =
                new MenuCombinationHistoryResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
                        "2026-11",
                        3L,
                        7L,
                        7L,
                        3.9,
                        0L,
                        1L,
                        2L,
                        3L,
                        1L
                );

        when(menuIntelligenceService.getCombinationHistory(null, 6))
                .thenReturn(List.of(history));

        mockMvc.perform(get("/api/menu-intelligence/combinations/history")
                        .param("months", "6")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].month").value("2026-11"))
                .andExpect(jsonPath("$[0].menuOccurrences").value(3))
                .andExpect(jsonPath("$[0].feedbackSubmissions").value(7))
                .andExpect(jsonPath("$[0].derivedAverageRating").value(3.9));

        verify(menuIntelligenceService).getCombinationHistory(null, 6);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnCombinationComparisonForOwner() throws Exception {

        MenuCombinationComparisonResponse comparison =
                new MenuCombinationComparisonResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
                        "Aloo Gobi",
                        "Paneer Masala",
                        new MenuCombinationComparisonResponse.WindowStatistics(
                                4L, 9L, 9L, 4.2),
                        new MenuCombinationComparisonResponse.WindowStatistics(
                                3L, 7L, 7L, 3.5),
                        "IMPROVED"
                );

        when(menuIntelligenceService.getCombinationComparison(null))
                .thenReturn(List.of(comparison));

        mockMvc.perform(
                        get("/api/menu-intelligence/combinations/comparison")
                                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].combinationSignature")
                        .value("LUNCH|12|34"))
                .andExpect(jsonPath("$[0].currentPeriod.derivedAverageRating")
                        .value(4.2))
                .andExpect(jsonPath("$[0].previousPeriod.derivedAverageRating")
                        .value(3.5))
                .andExpect(jsonPath("$[0].trend").value("IMPROVED"));

        verify(menuIntelligenceService).getCombinationComparison(null);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnCategoryStatusesForOwner() throws Exception {

        MenuIntelligenceCategoryStatusResponse response =
                new MenuIntelligenceCategoryStatusResponse(
                        AnalysisRunStatus.INSUFFICIENT_DATA,
                        LocalDate.of(2026, 11, 26),
                        LocalDate.of(2026, 12, 2),
                        LocalDateTime.of(2026, 12, 2, 23, 5),
                        List.of(
                                new MenuIntelligenceCategoryStatusResponse
                                        .CategoryStatus(
                                        IntelligenceCategory.DISH,
                                        IntelligenceCategoryStatus.ELIGIBLE,
                                        null,
                                        "This category was analysed."),
                                new MenuIntelligenceCategoryStatusResponse
                                        .CategoryStatus(
                                        IntelligenceCategory.MENU_COMBINATION,
                                        IntelligenceCategoryStatus.INELIGIBLE,
                                        "NO_ELIGIBLE_COMBINATIONS",
                                        "No menu combination met the "
                                                + "minimum thresholds.")
                        )
                );

        when(menuIntelligenceService.getCategoryStatuses())
                .thenReturn(response);

        mockMvc.perform(get("/api/menu-intelligence/categories")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runStatus")
                        .value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.periodStart").value("2026-11-26"))
                .andExpect(jsonPath("$.categories.length()").value(2))
                .andExpect(jsonPath("$.categories[0].category").value("DISH"))
                .andExpect(jsonPath("$.categories[0].status").value("ELIGIBLE"))
                .andExpect(jsonPath("$.categories[1].status")
                        .value("INELIGIBLE"))
                .andExpect(jsonPath("$.categories[1].skipReason")
                        .value("NO_ELIGIBLE_COMBINATIONS"));

        verify(menuIntelligenceService).getCategoryStatuses();
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnTheSupportingContextOfTheStatistics() throws Exception {

        MenuCombinationStatisticsResponse statistics =
                new MenuCombinationStatisticsResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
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
                        PerformanceClassification.CONSISTENTLY_POPULAR,
                        List.of(),
                        List.of(new MenuCombinationCommentResponse(
                                "The meal felt light today.",
                                3L)),
                        List.of(new MenuCombinationCommentResponse(
                                "Paneer was oily.",
                                2L)),
                        List.of(
                                new MenuCombinationMealOptionResponse(
                                        MealOption.FULL, 4L),
                                new MenuCombinationMealOptionResponse(
                                        MealOption.HALF, 5L)),
                        0.3
                );

        when(menuIntelligenceService.getCombinationStatistics(
                null, 6))
                .thenReturn(List.of(statistics));

        mockMvc.perform(get("/api/menu-intelligence/combinations/statistics")
                        .param("months", "6")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].overallComments.length()")
                        .value(1))
                .andExpect(jsonPath("$[0].overallComments[0].text")
                        .value("The meal felt light today."))
                .andExpect(jsonPath("$[0].overallComments[0].occurrences")
                        .value(3))
                .andExpect(jsonPath("$[0].pairDishComments.length()")
                        .value(1))
                .andExpect(jsonPath("$[0].pairDishComments[0].text")
                        .value("Paneer was oily."))
                .andExpect(jsonPath("$[0].mealOptionBreakdown.length()")
                        .value(2))
                .andExpect(jsonPath(
                        "$[0].mealOptionBreakdown[0].mealOption")
                        .value("FULL"))
                .andExpect(jsonPath(
                        "$[0].mealOptionBreakdown[0].feedbackSubmissions")
                        .value(4))
                .andExpect(jsonPath("$[0].mealOptionAverageDifference")
                        .value(0.3));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void shouldReturnTheRatingDistributionInTheHistory() throws Exception {

        MenuCombinationHistoryResponse history =
                new MenuCombinationHistoryResponse(
                        "LUNCH|12|34",
                        MealSession.LUNCH,
                        "2026-11",
                        3L,
                        7L,
                        7L,
                        3.9,
                        0L,
                        1L,
                        2L,
                        3L,
                        1L
                );

        when(menuIntelligenceService.getCombinationHistory(null, 6))
                .thenReturn(List.of(history));

        mockMvc.perform(get("/api/menu-intelligence/combinations/history")
                        .param("months", "6")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].oneStarCount").value(0))
                .andExpect(jsonPath("$[0].twoStarCount").value(1))
                .andExpect(jsonPath("$[0].threeStarCount").value(2))
                .andExpect(jsonPath("$[0].fourStarCount").value(3))
                .andExpect(jsonPath("$[0].fiveStarCount").value(1));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void shouldDenyCustomerAccessToCombinationSuggestions() throws Exception {

        mockMvc.perform(get("/api/menu-intelligence/combinations"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void shouldDenyCustomerAccessToCategoryStatuses() throws Exception {

        mockMvc.perform(get("/api/menu-intelligence/categories"))
                .andExpect(status().isForbidden());
    }

    /**
     * An absent period means the saved owner preference is used, so
     * the request must reach the trigger service unchanged. The
     * preference itself is resolved by the analysis period resolver.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void shouldTriggerAnalysisWithoutPeriodWhenNoPeriodIsGiven()
            throws Exception {

        when(menuIntelligenceTriggerService.triggerAnalysis(null))
                .thenReturn(true);

        mockMvc.perform(post("/api/menu-intelligence/analyze")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(menuIntelligenceTriggerService)
                .triggerAnalysis(null);
    }

    /**
     * A one-time override is forwarded to the trigger service as it
     * was requested.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void shouldForwardOneTimePeriodOverrideToTriggerService()
            throws Exception {

        when(menuIntelligenceTriggerService.triggerAnalysis(30))
                .thenReturn(true);

        mockMvc.perform(post("/api/menu-intelligence/analyze")
                        .param("periodDays", "30")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(menuIntelligenceTriggerService)
                .triggerAnalysis(30);
    }

    /**
     * An unsupported period is rejected explicitly and never falls
     * back to the saved preference.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void shouldRejectUnsupportedPeriodWithoutTriggeringAnalysis()
            throws Exception {

        mockMvc.perform(post("/api/menu-intelligence/analyze")
                        .param("periodDays", "14")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Analysis period must be one of "
                                + "[7, 15, 30] days."));

        verify(menuIntelligenceTriggerService, never())
                .triggerAnalysis(any());
    }
}
