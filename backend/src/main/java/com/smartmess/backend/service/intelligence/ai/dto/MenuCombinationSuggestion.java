package com.smartmess.backend.service.intelligence.ai.dto;

import com.smartmess.backend.enums.SuggestionPriority;

/**
 * One combination suggestion as returned by the AI model.
 *
 * <p>The combinationId must be one of the backend-generated eligible
 * combination IDs. The model must never invent a combination ID.
 */
public record MenuCombinationSuggestion(

        String combinationId,

        String observation,

        String recommendation,

        SuggestionPriority priority
) {
}
