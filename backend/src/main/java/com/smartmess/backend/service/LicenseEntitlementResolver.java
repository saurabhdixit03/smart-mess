package com.smartmess.backend.service;

import com.smartmess.backend.enums.LicenseTier;

/**
 * Resolves what a mess is allowed to do from its licence.
 *
 * <p>The resolver is the single place where a licence turns into an
 * entitlement. Every check in the application asks it, so that the
 * rules live in one place and cannot drift apart.
 */
public interface LicenseEntitlementResolver {

    /**
     * The entitlement of a mess.
     *
     * <p>A mess without a licence, or with a licence that is not
     * active, gets the entitlement of the tier of a mess without a
     * licence. The tier is not read from a licence that was
     * deactivated, because a deactivated licence grants nothing.
     *
     * @param messId the mess.
     * @return the entitlement of the mess.
     */
    LicenseEntitlement entitlementOf(Long messId);

    /**
     * The entitlement of a mess.
     *
     * <p>This overload is for the case where the licence is already
     * loaded, so that a caller that has the licence does not read it
     * a second time.
     */
    LicenseEntitlement entitlementOf(String tierCode);

    /**
     * The tier of a mess.
     *
     * @param messId the mess.
     * @return the tier, or {@link LicenseTier#NONE} when the mess has
     *         no active licence.
     */
    LicenseTier tierOf(Long messId);
}
