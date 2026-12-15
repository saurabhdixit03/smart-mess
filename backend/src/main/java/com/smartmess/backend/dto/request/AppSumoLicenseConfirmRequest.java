package com.smartmess.backend.dto.request;

/**
 * The confirmation of a staged AppSumo licence.
 *
 * @param stateId the identifier of the staged flow.
 */
public record AppSumoLicenseConfirmRequest(
        Long stateId
) {
}
