package com.smartmess.backend.service.intelligence.ai;

import com.smartmess.backend.enums.MealSession;
import com.smartmess.backend.enums.SuggestionPriority;

/**
 * A validated combination suggestion.
 *
 * <p>Every field is derived from the backend summary of an eligible
 * combination. The AI model only supplies the observation, the
 * recommendation and the priority.
 *
 * <p>The two primary dish IDs and names are stored in CANONICAL
 * SORTED ORDER, which is the same order used by the combination
 * signature. The canonical order is NOT the original Sabji slot
 * order, and the original slot roles are preserved separately in the
 * dish snapshot.
 *
 * @param combinationKey      canonical identity of the combination
 * @param mealSession         the session this combination belongs to
 * @param sabjiOneDishId      lower primary dish ID in canonical order
 * @param sabjiOneDishName    display name of the lower primary dish ID
 * @param sabjiTwoDishId      higher primary dish ID in canonical order
 * @param sabjiTwoDishName    display name of the higher primary dish ID
 * @param dishSnapshot        JSON snapshot of the full composition
 * @param observation         identified issue or improvement
 * @param recommendation      practical action for the mess owner
 * @param priority            suggestion priority
 */
public record ValidatedMenuCombinationSuggestion(

        String combinationKey,

        MealSession mealSession,

        Long sabjiOneDishId,

        String sabjiOneDishName,

        Long sabjiTwoDishId,

        String sabjiTwoDishName,

        String dishSnapshot,

        String observation,

        String recommendation,

        SuggestionPriority priority
) {
}
