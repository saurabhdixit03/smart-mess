package com.smartmess.backend.dto.response;

import java.time.LocalDateTime;

/**
 * A staged AppSumo licence that the owner can still confirm.
 *
 * <p>The complete license key is never part of the response.
 *
 * @param stateId    the identifier of the staged flow.
 * @param maskedKey  the masked license key.
 * @param status     the license status reported by AppSumo.
 * @param tier       the tier, when AppSumo reported one.
 * @param stagedAt   when the licence was staged.
 * @param expiresAt  when the flow stops being usable.
 */
public record AppSumoPendingLicenseResponse(
        Long stateId,
        String maskedKey,
        String status,
        Integer tier,
        LocalDateTime stagedAt,
        LocalDateTime expiresAt
) {
}
