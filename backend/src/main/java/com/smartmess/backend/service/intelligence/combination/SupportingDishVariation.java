package com.smartmess.backend.service.intelligence.combination;

/**
 * A supporting dish observed within a primary Sabji combination.
 *
 * Supporting dishes are secondary analytical dimensions. They never
 * contribute to the identity or the eligibility of a primary
 * combination.
 *
 * @param slot               the supporting menu slot
 * @param dishId             technical identity of the supporting dish
 * @param dishName           display name of the supporting dish
 * @param menuOccurrences    distinct menu instances that used this dish
 */
public record SupportingDishVariation(

        String slot,

        Long dishId,

        String dishName,

        long menuOccurrences
) {
}
