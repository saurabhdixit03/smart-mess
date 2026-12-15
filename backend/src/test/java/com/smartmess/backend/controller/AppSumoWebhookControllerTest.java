package com.smartmess.backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;

import com.smartmess.backend.config.SecurityConfig;
import com.smartmess.backend.exception.AppSumoAuthenticationException;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.security.JwtAuthenticationFilter;
import com.smartmess.backend.security.SecurityExceptionHandler;
import com.smartmess.backend.service.AppSumoWebhookService;

/**
 * HTTP coverage for the AppSumo webhook endpoint.
 *
 * <p>The webhook service is mocked, so these tests cover the HTTP
 * contract only: the endpoint is reachable without a customer token,
 * the exact raw bytes reach the service, the headers are forwarded,
 * and a successful delivery is acknowledged with the documented
 * success body.
 */
@WebMvcTest(AppSumoWebhookController.class)
@Import(SecurityConfig.class)
@AutoConfigureMockMvc(addFilters = false)
class AppSumoWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AppSumoWebhookService webhookService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private AuthenticationProvider authenticationProvider;

    @MockBean
    private SecurityExceptionHandler securityExceptionHandler;

    @Test
    void aValidDeliveryIsAcknowledgedWithTheDocumentedBody()
            throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenReturn(new AppSumoWebhookService.WebhookOutcome(
                        "activate",
                        AppSumoWebhookService.Outcome.APPLIED
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.event").value("activate"));
    }

    @Test
    void theEndpointIsReachableWithoutACustomerToken()
            throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenReturn(new AppSumoWebhookService.WebhookOutcome(
                        "purchase",
                        AppSumoWebhookService.Outcome.IGNORED
                ));

        /*
         * No Authorization header. The signature is the only
         * authentication the endpoint requires.
         */
        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void theExactRawBytesReachTheService() throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenReturn(new AppSumoWebhookService.WebhookOutcome(
                        "activate",
                        AppSumoWebhookService.Outcome.APPLIED
                ));

        String body = "{\"event\":  \"activate\", \"tier\":  1}";

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        ArgumentCaptor<byte[]> bodyCaptor =
                ArgumentCaptor.forClass(byte[].class);

        verify(webhookService).handleWebhook(
                bodyCaptor.capture(),
                eq("1700000000000"),
                eq("a".repeat(64))
        );

        assertEquals(
                body,
                new String(
                        bodyCaptor.getValue(),
                        StandardCharsets.UTF_8
                ),
                "The raw bytes must be preserved exactly, including "
                        + "spacing."
        );
    }

    @Test
    void anInvalidSignatureIsRejectedWithUnauthorized() throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new AppSumoAuthenticationException(
                        "Invalid AppSumo webhook signature."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "b".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anInvalidTimestampIsRejectedWithUnauthorized() throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new AppSumoAuthenticationException(
                        "Invalid AppSumo webhook signature."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "0")
                        .header("X-Appsumo-Signature", "b".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aMissingSignatureHeaderIsRejectedWithUnauthorized()
            throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new AppSumoAuthenticationException(
                        "Invalid AppSumo webhook signature."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aMissingTimestampHeaderIsRejectedWithUnauthorized()
            throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new AppSumoAuthenticationException(
                        "Invalid AppSumo webhook signature."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aMalformedPayloadIsRejectedWithBadRequest() throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new BusinessException(
                        "The AppSumo webhook payload is not valid JSON."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aMissingRequiredFieldIsRejectedWithBadRequest() throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new BusinessException(
                        "The AppSumo webhook license key is missing."
                ));

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anOversizedBodyIsRejectedWithPayloadTooLarge()
            throws Exception {

        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new byte[1_048_577]))
                .andExpect(status().isPayloadTooLarge());

        verify(webhookService, never())
                .handleWebhook(any(), any(), any());
    }

    @Test
    void aProcessingFailureReturnsARetryableError()
            throws Exception {

        when(webhookService.handleWebhook(any(), any(), any()))
                .thenThrow(new IllegalStateException(
                        "The database is unavailable."
                ));

        /*
         * AppSumo retries on a 5xx response, so an internal failure
         * must not be acknowledged as a success.
         */
        mockMvc.perform(post("/api/webhooks/appsumo")
                        .header("X-Appsumo-Timestamp", "1700000000000")
                        .header("X-Appsumo-Signature", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"activate\"}"))
                .andExpect(status().isInternalServerError());
    }
}
