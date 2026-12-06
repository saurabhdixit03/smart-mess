package com.smartmess.backend.dto.request;

import com.smartmess.backend.validation.SupportedAnalysisPeriod;

import jakarta.validation.constraints.NotNull;

public record UpdateAnalysisPeriodRequest(

        @NotNull(message = "Analysis period is required.")
        @SupportedAnalysisPeriod
        Integer analysisPeriodDays

) {
}
