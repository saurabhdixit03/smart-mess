package com.smartmess.backend.service;

import com.smartmess.backend.enums.LicenseTier;

/**
 * What a licence tier allows a mess to do.
 *
 * <p>The entitlement is a small, explicit value. It is not a rules
 * engine and it does not grow: every field is a limit that the
 * application actually checks.
 *
 * @param tier                        the tier this entitlement belongs to.
 * @param maxCustomers                the number of customers a mess may
 *                                    register. A negative value means
 *                                    there is no limit.
 * @param maxHistoryMonths            the number of months of history the
 *                                    AI analysis may look back over. A
 *                                    negative value means there is no
 *                                    limit.
 * @param menuIntelligenceEnabled     whether the AI menu intelligence may
 *                                    be used at all.
 * @param advancedInsightsEnabled     whether the advanced insights may be
 *                                    used.
 */
public record LicenseEntitlement(
        LicenseTier tier,
        int maxCustomers,
        int maxHistoryMonths,
        boolean menuIntelligenceEnabled,
        boolean advancedInsightsEnabled
) {

    /*
     * The value that means "no limit".
     */
    public static final int UNLIMITED = -1;

    /**
     * The entitlement of a mess without a licence.
     *
     * <p>It grants exactly what the application granted before the
     * licensing integration existed, so a mess that has not linked a
     * licence does not lose anything it had.
     */
    public static LicenseEntitlement none() {

        return new LicenseEntitlement(
                LicenseTier.NONE,
                UNLIMITED,
                UNLIMITED,
                true,
                true
        );
    }

    /**
     * Whether the customer limit is reached.
     *
     * @param currentCount the number of customers the mess has.
     */
    public boolean isCustomerLimitReached(long currentCount) {

        if (maxCustomers < 0) {
            return false;
        }

        return currentCount >= maxCustomers;
    }

    /**
     * Clamps a requested history window to the limit of the tier.
     *
     * <p>A tier without a limit returns the requested window
     * unchanged. The window is never returned below one month, because
     * a window of zero months has no meaning.
     */
    public int clampHistoryMonths(int requestedMonths) {

        if (requestedMonths < 1) {
            requestedMonths = 1;
        }

        if (maxHistoryMonths < 0) {
            return requestedMonths;
        }

        return Math.min(requestedMonths, maxHistoryMonths);
    }
}
