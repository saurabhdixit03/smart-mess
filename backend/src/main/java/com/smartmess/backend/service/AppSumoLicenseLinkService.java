package com.smartmess.backend.service;

import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;

/**
 * Links a staged AppSumo licence to a mess.
 *
 * <p>The linking is a single transaction. The licence and its key
 * record are written together, so a failure never leaves a licence
 * without its key or a key without its licence.
 */
public interface AppSumoLicenseLinkService {

    /**
     * Links a license key to a mess.
     *
     * <p>The licence belongs to the mess, not to an individual
     * customer. A licence that is already linked to another mess is
     * refused, and a mess that already has a different licence is
     * refused.
     *
     * <p>The event watermark of the key is the authority on its
     * status. The status reported by AppSumo is only used to seed a
     * key that has no webhook history, so that a stale answer from
     * AppSumo can never overwrite a newer event.
     *
     * @param licenseKey the complete license key.
     * @param messId     the mess the licence belongs to.
     * @param apiStatus  the status AppSumo reported, used only when
     *                   the key has no webhook history.
     * @param tierCode   the tier code, or null.
     * @return the linked licence.
     */
    AppSumoLinkedLicense link(
            String licenseKey,
            Long messId,
            String apiStatus,
            String tierCode);

    /**
     * The licence of a mess, if it has one.
     *
     * @param messId the mess.
     * @return the licence, or null when the mess has none.
     */
    AppSumoLinkedLicense currentLicenseOfMess(Long messId);
}
