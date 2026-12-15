package com.smartmess.backend.enums;

/**
 * The licence tiers of the Smart Mess product on AppSumo.
 *
 * <p>AppSumo reports a tier as an integer. The integer is stored on
 * the licence as a tier code, so that the mapping from an AppSumo
 * tier to a Smart Mess tier survives a change of the AppSumo product
 * configuration.
 *
 * <p>The tier itself carries no limits. The limits of a tier live in
 * the configuration, because they are a commercial decision and not a
 * property of the code.
 */
public enum LicenseTier {

    /*
     * The tier of a mess that has no licence linked.
     *
     * <p>A mess without a licence is not a mess with a bad licence. It
     * is a mess that has not bought one, and the limits of this tier
     * are the limits the application has always applied. It is the
     * safe default, because it grants exactly what the application
     * granted before the licensing integration existed.
     */
    NONE,

    /*
     * The first paid tier.
     */
    TIER_1,

    /*
     * The second paid tier.
     */
    TIER_2,

    /*
     * The third paid tier.
     */
    TIER_3
}
