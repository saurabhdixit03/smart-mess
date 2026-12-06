package com.smartmess.backend.dto.response.ai;

/**
 * A supporting dish observed within a primary Sabji combination.
 *
 * <p>Supporting dishes are secondary analytical dimensions. They never
 * contribute to the identity or the eligibility of a primary
 * combination.
 */
public record MenuCombinationSupportingVariationResponse(

        String slot,

        Long dishId,

        String dishName,

        long menuOccurrences
) {
}
