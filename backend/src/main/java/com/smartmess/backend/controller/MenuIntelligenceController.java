
package com.smartmess.backend.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.smartmess.backend.dto.response.ApiResponse;
import com.smartmess.backend.dto.response.DishFeedbackAnalyticsResponse;
import com.smartmess.backend.dto.response.DishIntelligenceResponse;
import com.smartmess.backend.dto.response.DishRatingAnalyticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationComparisonResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationHistoryResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationStatisticsResponse;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceCategoryStatusResponse;
import com.smartmess.backend.dto.response.ai.MenuIntelligenceOverviewResponse;
import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.service.MenuIntelligenceService;
import com.smartmess.backend.service.intelligence.AnalysisPeriodResolver;
import com.smartmess.backend.service.intelligence.ai.MenuIntelligenceTriggerService;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/menu-intelligence")
public class MenuIntelligenceController {

    private final MenuIntelligenceService menuIntelligenceService;
    private final MenuIntelligenceTriggerService triggerService;

    public MenuIntelligenceController(
            MenuIntelligenceService menuIntelligenceService,
            MenuIntelligenceTriggerService triggerService) {

        this.menuIntelligenceService = menuIntelligenceService;
        this.triggerService = triggerService;
    }

    @GetMapping("/dish-ratings")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<DishRatingAnalyticsResponse>>
            getDishRatingAnalytics() {

        return ResponseEntity.ok(
                menuIntelligenceService.getDishRatingAnalytics());
    }

    @GetMapping("/dish-feedback")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<DishFeedbackAnalyticsResponse>>
            getDishFeedbackAnalytics() {

        return ResponseEntity.ok(
                menuIntelligenceService.getDishFeedbackAnalytics());
    }

    @GetMapping("/dishes")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<DishIntelligenceResponse>>
            getDishIntelligence() {

        return ResponseEntity.ok(
                menuIntelligenceService.getDishIntelligence());
    }

    @GetMapping("/overview")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<MenuIntelligenceOverviewResponse>
            getIntelligenceOverview() {

        return ResponseEntity.ok(
                menuIntelligenceService.getIntelligenceOverview());
    }

    @GetMapping("/combinations")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<MenuCombinationSuggestionResponse>>
            getCombinationSuggestions(
            @RequestParam(required = false) MealSession mealSession) {

        return ResponseEntity.ok(
                menuIntelligenceService.getCombinationSuggestions(
                        mealSession));
    }

    @GetMapping("/combinations/statistics")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<MenuCombinationStatisticsResponse>>
            getCombinationStatistics(
            @RequestParam(required = false) MealSession mealSession,
            @RequestParam(required = false) Integer months) {

        return ResponseEntity.ok(
                menuIntelligenceService.getCombinationStatistics(
                        mealSession,
                        months));
    }

    @GetMapping("/combinations/history")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<MenuCombinationHistoryResponse>>
            getCombinationHistory(
            @RequestParam(required = false) MealSession mealSession,
            @RequestParam(required = false) Integer months) {

        return ResponseEntity.ok(
                menuIntelligenceService.getCombinationHistory(
                        mealSession,
                        months));
    }

    @GetMapping("/combinations/comparison")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<MenuCombinationComparisonResponse>>
            getCombinationComparison(
            @RequestParam(required = false) MealSession mealSession) {

        return ResponseEntity.ok(
                menuIntelligenceService.getCombinationComparison(
                        mealSession));
    }

    @GetMapping("/categories")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<MenuIntelligenceCategoryStatusResponse>
            getCategoryStatuses() {

        return ResponseEntity.ok(
                menuIntelligenceService.getCategoryStatuses());
    }

    @PostMapping("/analyze")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiResponse<Void>> analyzeMenuIntelligence(
            @RequestParam(required = false) Integer periodDays,
            HttpServletRequest request) {

        try {

            /*
             * An unsupported period is rejected explicitly. It never
             * falls back to the saved preference. An absent period is
             * not rejected, because it means the saved preference is
             * used, which the resolver applies.
             */
            if (periodDays != null) {
                AnalysisPeriodResolver.validatePeriodDays(
                        periodDays
                );
            }

            boolean successful = triggerService.triggerAnalysis(
                    periodDays
            );

            if (!successful) {
                return ResponseEntity
                        .status(HttpStatus.BAD_GATEWAY)
                        .body(ApiResponse.failure(
                                "AI menu analysis could not be completed. Please try again later.",
                                request.getRequestURI(),
                                null
                        ));
            }

            return ResponseEntity.ok(
                    ApiResponse.success(
                            "AI menu analysis completed successfully.",
                            request.getRequestURI(),
                            null
                    )
            );

        } catch (IllegalStateException exception) {

            return ResponseEntity
                    .status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.failure(
                            "AI menu analysis is currently unavailable.",
                            request.getRequestURI(),
                            null
                    ));
        }
    }
}
