package com.smartmess.backend.service.intelligence.combination;

/**
 * The backend eligibility decision for one menu combination.
 *
 * Eligibility is decided in Java before any AI request is made, so a
 * combination without sufficient evidence is never offered to the
 * model for interpretation.
 *
 * @param combinationKey   canonical identity of the combination
 * @param eligible         whether the evidence meets the thresholds
 * @param reason           why the combination was skipped, or null when eligible
 */
public record MenuCombinationEligibility(

        String combinationKey,

        boolean eligible,

        String reason
) {

    public static MenuCombinationEligibility eligible(
            String combinationKey) {

        return new MenuCombinationEligibility(
                combinationKey,
                true,
                null
        );
    }

    public static MenuCombinationEligibility insufficient(
            String combinationKey,
            String reason) {

        return new MenuCombinationEligibility(
                combinationKey,
                false,
                reason
        );
    }
}
