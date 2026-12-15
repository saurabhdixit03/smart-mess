package com.smartmess.backend.dto.response;

import java.time.LocalDateTime;

/**
 * The licence of a mess, as shown to its owner.
 *
 * <p>The complete license key is never part of the response. Only a
 * masked form is shown, so that a screen can identify the licence
 * without the key ever reaching the client.
 *
 * @param linked       whether a licence is linked to the mess.
 * @param status       the license status.
 * @param tierCode     the tier code.
 * @param reconciled   whether an unmatched watermark was transferred
 *                     onto the linked key.
 * @param maskedKey    the masked license key.
 */
public record AppSumoLicenseResponse(
        boolean linked,
        String status,
        String tierCode,
        boolean reconciled,
        String maskedKey
) {
}
