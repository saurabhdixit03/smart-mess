package com.smartmess.backend.controller;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.smartmess.backend.dto.response.AppSumoWebhookResponse;
import com.smartmess.backend.service.AppSumoWebhookService;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The AppSumo webhook endpoint.
 *
 * <p>Authenticated by the AppSumo signature, not by a customer token.
 * The security configuration permits only this POST endpoint.
 *
 * <p>The exact raw request bytes are read before the payload is
 * parsed, because AppSumo signs those bytes and re-serializing a
 * parsed body can change spacing, key ordering or escaping.
 */
@RestController
@RequestMapping("/api/webhooks/appsumo")
public class AppSumoWebhookController {

    private static final int MAX_BODY_BYTES = 1_048_576;

    private final AppSumoWebhookService webhookService;

    private static final Logger log =
            LoggerFactory.getLogger(
                    AppSumoWebhookController.class
            );

    public AppSumoWebhookController(
            AppSumoWebhookService webhookService) {

        this.webhookService = webhookService;
    }

    @PostMapping
    public ResponseEntity<AppSumoWebhookResponse> handleWebhook(
            @RequestHeader(
                    name = "X-Appsumo-Timestamp",
                    required = false
            )
            String timestamp,

            @RequestHeader(
                    name = "X-Appsumo-Signature",
                    required = false
            )
            String signature,

            HttpServletRequest request) throws IOException {

        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            return ResponseEntity
                    .status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .build();
        }

        byte[] rawBody =
                request.getInputStream()
                        .readNBytes(MAX_BODY_BYTES + 1);

        if (rawBody.length > MAX_BODY_BYTES) {
            return ResponseEntity
                    .status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .build();
        }

        AppSumoWebhookService.WebhookOutcome outcome =
                webhookService.handleWebhook(
                        rawBody,
                        timestamp,
                        signature
                );

        log.info(
                "AppSumo webhook processed; event={} outcome={}.",
                outcome.event(),
                outcome.outcome()
        );

        return ResponseEntity.ok(
                AppSumoWebhookResponse.accepted(outcome.event())
        );
    }
}
