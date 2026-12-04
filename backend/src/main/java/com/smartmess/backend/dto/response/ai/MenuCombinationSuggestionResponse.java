package com.smartmess.backend.dto.response.ai;

import java.time.LocalDate;

import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.enums.SuggestionPriority;

/**
 * One persisted menu combination suggestion with its evidence
 * snapshot.
 *
 * <p>The primary pair is exposed in canonical sorted order, which is
 * the same order used by the combination signature. The original
 * Sabji slot roles are exposed separately from the parsed dish
 * snapshot.
 */
public record MenuCombinationSuggestionResponse(

        String combinationSignature,

        MealSession mealSession,

        Long sabjiOneDishId,

        String sabjiOneDishName,

        Long sabjiTwoDishId,

        String sabjiTwoDishName,

        OriginalSlotRoles originalSlots,

        String observation,

        String recommendation,

        SuggestionPriority priority,

        LocalDate periodStart,

        LocalDate periodEnd,

        String dishSnapshot
) {

    /**
     * The original Sabji slot roles as they were observed when the
     * combination was served. The canonical order of the primary
     * pair is not the original slot order.
     *
     * <p>A slot is null when the original role information was not
     * available in the dish snapshot.
     */
    public record OriginalSlotRoles(

            SlotDish sabjiOne,

            SlotDish sabjiTwo
    ) {
    }

    /**
     * One dish as it was placed in an original menu slot.
     */
    public record SlotDish(

            Long dishId,

            String dishName
    ) {
    }
}
