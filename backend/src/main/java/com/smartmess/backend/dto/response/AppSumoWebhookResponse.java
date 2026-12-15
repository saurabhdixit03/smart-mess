package com.smartmess.backend.dto.response;

/**
 * The acknowledgement of an AppSumo webhook delivery.
 *
 * <p>AppSumo treats a 2xx response as failed unless the body is JSON
 * containing a success flag, so the acknowledgement always carries
 * {@code success} true.
 */
public record AppSumoWebhookResponse(

        boolean success,

        String event
) {

    public static AppSumoWebhookResponse accepted(String event) {
        return new AppSumoWebhookResponse(true, event);
    }
}
