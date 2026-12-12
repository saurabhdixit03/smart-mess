package com.smartmess.backend.dto.request;

/**
 * The AppSumo webhook payload.
 *
 * <p>Only the documented fields are modelled. The payload is parsed
 * from the exact bytes AppSumo signed, after the signature has been
 * verified.
 *
 * <p>{@code licenseStatus} is recorded for diagnostics only. A
 * deactivate event can carry {@code ACTIVE}, so the event type, not
 * this value, decides whether a licence is revoked.
 */
public record AppSumoWebhookRequest(

        String licenseKey,

        String prevLicenseKey,

        String event,

        Long eventTimestamp,

        Long createdAt,

        String licenseStatus,

        Integer tier,

        Boolean test,

        String parentLicenseKey,

        String partnerPlanName,

        Integer unitQuantity
) {
}
