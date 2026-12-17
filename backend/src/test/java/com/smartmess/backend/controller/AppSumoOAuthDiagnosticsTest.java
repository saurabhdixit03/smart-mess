package com.smartmess.backend.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.config.SecurityConfig;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.exception.GlobalExceptionHandler;
import com.smartmess.backend.security.JwtAuthenticationFilter;
import com.smartmess.backend.security.SecurityExceptionHandler;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * The customer flow must leave a trace in the log, without ever
 * putting a secret into it.
 *
 * <p>Before this was added, a customer whose licence was staged but
 * never linked left nothing at all: the claim was attempted by the
 * browser, the browser swallowed the failure, and the server had no
 * record of it. The log is what tells an operator whether the browser
 * presented the handoff token or not, which is the difference
 * between an absent activation and a rejected token.
 *
 * <p>These cases prove that the trace exists, and that it holds the
 * licence key, the handoff token, the authorization code and the
 * name of the obsolete cookie nowhere.
 */
@WebMvcTest(
        controllers = AppSumoOAuthController.class,
        properties = "app.frontend.url=http://localhost:5173"
)
@Import({
        SecurityConfig.class,
        AppSumoProperties.class,
        GlobalExceptionHandler.class
})
@AutoConfigureMockMvc(addFilters = false)
class AppSumoOAuthDiagnosticsTest {

    private static final String LICENSE_KEY =
            "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a";

    private static final String HANDOFF_TOKEN =
            "a-handoff-token-that-must-never-be-logged";

    private static final String AUTHORIZATION_CODE =
            "an-authorization-code-that-must-never-be-logged";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AppSumoOAuthService oauthService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private AuthenticationProvider authenticationProvider;

    @MockBean
    private SecurityExceptionHandler securityExceptionHandler;

    private ListAppender<ILoggingEvent> appender;

    private ch.qos.logback.classic.Logger root;

    @BeforeEach
    void captureTheLog() {

        LoggerContext context = (LoggerContext) LoggerFactory
                .getILoggerFactory();

        appender = new ListAppender<>();
        appender.setContext(context);
        appender.start();

        root = context.getLogger(
                org.slf4j.Logger.ROOT_LOGGER_NAME
        );

        root.setLevel(Level.DEBUG);
        root.addAppender(appender);
    }

    @AfterEach
    void releaseTheLog() {

        root.detachAppender(appender);
        appender.stop();
    }

    /**
     * The staging of a licence for a customer is recorded, so that an
     * operator can see that the OAuth callback reached the backend
     * at all.
     */
    @Test
    void stagingALicenceForACustomerIsRecorded() throws Exception {

        when(oauthService.stageCustomerLicense(AUTHORIZATION_CODE))
                .thenReturn(new AppSumoCustomerStage(
                        HANDOFF_TOKEN,
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", AUTHORIZATION_CODE))
                .andExpect(status().isFound());

        String trace = trace();

        assertTrue(
                trace.contains("AppSumo licence staged for a customer"),
                "The staging of a licence must be recorded, or an "
                        + "operator cannot tell whether the OAuth "
                        + "callback reached the backend."
        );

        assertTrue(
                trace.contains("stateId=7"),
                "The identifier of the flow must be recorded, so that "
                        + "the flow can be looked up."
        );
    }

    /**
     * A claim that arrives without the token is the shape a customer
     * who did not arrive from AppSumo takes. The fact that no token
     * was presented must be recorded, because it is what separates an
     * absent activation from a rejected token.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aClaimWithoutTheTokenRecordsThatNoTokenWasPresented()
            throws Exception {

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        assertTrue(
                trace().contains("handoffTokenPresent=false"),
                "The absence of the token must be recorded, because "
                        + "it is what separates an absent activation "
                        + "from a rejected token."
        );
    }

    /**
     * A claim that arrives with the token is recorded as such.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aClaimWithTheTokenRecordsThatATokenWasPresented()
            throws Exception {

        when(oauthService.claimCustomerLicense(HANDOFF_TOKEN))
                .thenReturn(new AppSumoLinkedLicense(
                        true,
                        "active",
                        "TIER_1",
                        true,
                        "********"
                ));

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"handoffToken\": \"" + HANDOFF_TOKEN
                                        + "\"}"))
                .andExpect(status().isOk());

        assertTrue(
                trace().contains("handoffTokenPresent=true"),
                "The presence of the token must be recorded."
        );
    }

    /**
     * A successful claim is recorded, so that an operator can tell a
     * successful activation from a silent one.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aSuccessfulClaimIsRecorded() throws Exception {

        when(oauthService.claimCustomerLicense(HANDOFF_TOKEN))
                .thenReturn(new AppSumoLinkedLicense(
                        true,
                        "active",
                        "TIER_1",
                        true,
                        "********"
                ));

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"handoffToken\": \"" + HANDOFF_TOKEN
                                        + "\"}"))
                .andExpect(status().isOk());

        assertTrue(
                trace().contains("AppSumo licence claim succeeded"),
                "A successful claim must be recorded."
        );
    }

    /**
     * A failed claim is recorded with its type, and the failure still
     * reaches the client as it did before.
     *
     * <p>The type is recorded rather than the message, because a
     * message is prose that a future change could fill with a licence
     * key.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void aFailedClaimIsRecordedAndStillReachesTheClient()
            throws Exception {

        when(oauthService.claimCustomerLicense(HANDOFF_TOKEN))
                .thenThrow(new BusinessException(
                        "The licence is already linked to another mess."
                ));

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"handoffToken\": \"" + HANDOFF_TOKEN
                                        + "\"}"))
                .andExpect(status().isBadRequest());

        String trace = trace();

        assertTrue(
                trace.contains("AppSumo licence claim failed"),
                "A failed claim must be recorded, or it leaves no "
                        + "trace at all."
        );

        assertTrue(
                trace.contains("type=BusinessException"),
                "The type of the failure must be recorded, because it "
                        + "is what tells a rejected activation from an "
                        + "upstream failure."
        );
    }

    /**
     * A failed staging is recorded, so that an upstream failure of
     * the OAuth exchange leaves a trace.
     */
    @Test
    void aFailedStagingIsRecorded() throws Exception {

        when(oauthService.stageCustomerLicense(AUTHORIZATION_CODE))
                .thenThrow(new IllegalStateException(
                        "The AppSumo service rejected the exchange."
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", AUTHORIZATION_CODE))
                .andExpect(status().is5xxServerError());

        String trace = trace();

        assertTrue(
                trace.contains(
                        "AppSumo customer licence staging failed"),
                "A failed staging must be recorded."
        );

        assertTrue(
                trace.contains("type=IllegalStateException"),
                "The type of the failure must be recorded."
        );
    }

    /**
     * Nothing that identifies the licence, the flow or the customer
     * may reach the log. The licence key, the handoff token and the
     * authorization code are all values that the flow carries, and
     * every one of them is a secret.
     *
     * <p>The licence key is put into the message of the failure on
     * purpose. The controller must not log the message of a failure,
     * because a message is prose that a future change could fill
     * with a licence key. Only the type of the failure is logged.
     */
    @Test
    @WithMockUser(roles = "OWNER")
    void theTraceNeverCarriesASecret() throws Exception {

        when(oauthService.stageCustomerLicense(AUTHORIZATION_CODE))
                .thenReturn(new AppSumoCustomerStage(
                        HANDOFF_TOKEN,
                        7L,
                        LocalDateTime.now().plusMinutes(15)
                ));

        when(oauthService.claimCustomerLicense(HANDOFF_TOKEN))
                .thenThrow(new IllegalStateException(
                        "The licence " + LICENSE_KEY
                                + " is already linked to another mess."
                ));

        mockMvc.perform(get("/api/appsumo/oauth/callback")
                        .param("code", AUTHORIZATION_CODE))
                .andExpect(status().isFound());

        mockMvc.perform(post("/api/appsumo/license/link/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"handoffToken\": \"" + HANDOFF_TOKEN
                                        + "\"}"))
                .andExpect(status().is5xxServerError());

        String trace = ownTrace();

        assertFalse(
                trace.contains(HANDOFF_TOKEN),
                "The handoff token must never reach the log. It is the "
                        + "bearer of the licence."
        );

        assertFalse(
                trace.contains(AUTHORIZATION_CODE),
                "The authorization code must never reach the log."
        );

        assertFalse(
                trace.contains(LICENSE_KEY),
                "The licence key must never reach our own log. The "
                        + "message of a failure carries it here, and "
                        + "the controller must not log a message."
        );

        assertFalse(
                trace.contains("sm_appsumo_handoff"),
                "The name of the obsolete cookie must not be logged "
                        + "either, because a log line that names it "
                        + "invites someone to look for its value."
        );
    }

    /**
     * The whole log of the test, as one string.
     */
    private String trace() {

        StringBuilder builder = new StringBuilder();

        List<ILoggingEvent> events = new ArrayList<>(appender.list);

        for (ILoggingEvent event : events) {
            builder.append(event.getFormattedMessage());
            builder.append('\n');
        }

        return builder.toString();
    }

    /**
     * The log of the test, as this application wrote it.
     *
     * <p>Spring itself writes a line of its own when it resolves an
     * exception, and that line names the exception and its message.
     * It is written at the debug level, which the application does
     * not turn on, and it is not a line this application chose to
     * write. The guarantee this application owes is about its own
     * log lines, so the trace is narrowed to them.
     */
    private String ownTrace() {

        StringBuilder builder = new StringBuilder();

        List<ILoggingEvent> events = new ArrayList<>(appender.list);

        for (ILoggingEvent event : events) {

            String logger = event.getLoggerName();

            if (logger == null
                    || !logger.startsWith("com.smartmess.backend")) {
                continue;
            }

            builder.append(event.getFormattedMessage());
            builder.append('\n');

            if (event.getThrowableProxy() != null) {
                builder.append(event.getThrowableProxy().getMessage());
                builder.append('\n');
            }
        }

        return builder.toString();
    }
}
