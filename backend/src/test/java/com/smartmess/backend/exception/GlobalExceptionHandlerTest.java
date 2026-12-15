package com.smartmess.backend.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import com.smartmess.backend.dto.response.ApiResponse;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;

import org.slf4j.LoggerFactory;

/**
 * The global exception handler must not put a secret into a log.
 *
 * <p>The handler logs an unexpected exception with its whole cause
 * chain, because the cause is what tells an operator what went
 * wrong. The AppSumo API client is the one component whose cause
 * chain used to hold a license key and an access token, because the
 * underlying HTTP exception puts the requested URI into its
 * message. These cases prove that the chain that reaches the
 * handler is free of them.
 */
class GlobalExceptionHandlerTest {

    private static final String LICENSE_KEY =
            "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a";

    private static final String ACCESS_TOKEN =
            "an-access-token-that-must-never-be-logged";

    private GlobalExceptionHandler handler;

    private ListAppender<ILoggingEvent> appender;

    private ch.qos.logback.classic.Logger root;

    @BeforeEach
    void captureTheLog() {

        handler = new GlobalExceptionHandler();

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
     * The failure of an AppSumo call must not put the license key
     * into the log.
     *
     * <p>The key travels in the path of the Licensing API request,
     * and the exception of the HTTP client puts the requested URI
     * into its message.
     */
    @Test
    void anAppSumoFailureDoesNotLogTheLicenseKey() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo license details could not be retrieved.",
                new IllegalStateException(
                        "I/O error on GET request for "
                                + "\"https://api.licensing.appsumo.com"
                                + "/v2/licenses/" + LICENSE_KEY
                                + "\": Connection refused"
                )
        );

        handler.handleException(failure, request());

        String trace = capturedTrace();

        assertFalse(
                trace.contains(LICENSE_KEY),
                "The license key was logged by the global handler: "
                        + trace
        );
    }

    /**
     * The failure of an AppSumo call must not put the access token
     * into the log.
     */
    @Test
    void anAppSumoFailureDoesNotLogTheAccessToken() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo license could not be retrieved.",
                new IllegalStateException(
                        "I/O error on GET request for "
                                + "\"https://appsumo.com/openid"
                                + "/license_key/?access_token="
                                + ACCESS_TOKEN + "\": timed out"
                )
        );

        handler.handleException(failure, request());

        String trace = capturedTrace();

        assertFalse(
                trace.contains(ACCESS_TOKEN),
                "The access token was logged by the global handler: "
                        + trace
        );
    }

    /**
     * The cause must stay useful for an operator.
     *
     * <p>The type of the underlying failure is what tells an
     * operator whether the service was unreachable or refused the
     * request, so it is kept.
     */
    @Test
    void theTypeOfTheUnderlyingFailureIsKeptForTheLog() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo license details could not be retrieved.",
                new IllegalStateException("Connection refused")
        );

        handler.handleException(failure, request());

        String trace = capturedTrace();

        assertTrue(
                trace.contains(
                        IllegalStateException.class.getName()
                ),
                "The type of the underlying failure must be kept, so "
                        + "that the failure can be diagnosed. The trace "
                        + "was: " + trace
        );
    }

    /**
     * The message returned to the client must not hold a secret
     * either.
     */
    @Test
    void theMessageReturnedToTheClientHoldsNoSecret() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo license details could not be retrieved.",
                new IllegalStateException(
                        "I/O error on GET request for "
                                + "\"https://api.licensing.appsumo.com"
                                + "/v2/licenses/" + LICENSE_KEY + "\""
                )
        );

        ResponseEntity<ApiResponse<Void>> response =
                handler.handleException(failure, request());

        String body = response.getBody().getMessage();

        assertFalse(
                body.contains(LICENSE_KEY),
                "The response to the client held the license key: "
                        + body
        );
    }

    /**
     * A failure of an AppSumo call is a bad gateway, and not an
     * internal error. The failure is upstream of this application.
     */
    @Test
    void anAppSumoFailureIsAnsweredWithABadGateway() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo authorization could not be completed.",
                "token",
                400,
                "invalid_request",
                null
        );

        ResponseEntity<ApiResponse<Void>> response =
                handler.handleAppSumoApiException(failure, request());

        assertEquals(
                HttpStatus.BAD_GATEWAY,
                response.getStatusCode(),
                "The failure is upstream, so it must be a bad gateway."
        );

        assertFalse(
                response.getBody().isSuccess(),
                "The response must not report a success."
        );
    }

    /**
     * The response to the client must not expose anything the
     * upstream said.
     */
    @Test
    void theBadGatewayResponseExposesNoUpstreamDetail() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo authorization could not be completed.",
                "token",
                400,
                "invalid_request",
                null
        );

        ResponseEntity<ApiResponse<Void>> response =
                handler.handleAppSumoApiException(failure, request());

        String body = response.getBody().getMessage();

        assertFalse(
                body.contains("invalid_request"),
                "The response must not carry the upstream error: "
                        + body
        );

        assertFalse(
                body.contains("token"),
                "The response must not carry the endpoint: " + body
        );

        assertFalse(
                body.contains("400"),
                "The response must not carry the upstream status: "
                        + body
        );
    }

    /**
     * The log line has to name the endpoint and carry the status, so
     * that an operator can tell the token exchange apart from the
     * license retrieval and can see what AppSumo answered.
     */
    @Test
    void theBadGatewayIsLoggedWithTheEndpointAndTheStatus() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo authorization could not be completed.",
                "token",
                400,
                "invalid_request",
                null
        );

        handler.handleAppSumoApiException(failure, request());

        String trace = capturedTrace();

        assertTrue(
                trace.contains("endpoint=token"),
                "The endpoint must be logged. The trace was: " + trace
        );

        assertTrue(
                trace.contains("status=400"),
                "The status must be logged. The trace was: " + trace
        );

        assertTrue(
                trace.contains("error=invalid_request"),
                "The upstream error must be logged. The trace was: "
                        + trace
        );
    }

    /**
     * The log line must not carry the cause chain of the failure.
     *
     * <p>The cause of the token endpoint failure holds the request
     * URI of the exchange, and the message of the HTTP exception of
     * the underlying client holds the request body with the
     * authorization code and the client secret.
     */
    @Test
    void theBadGatewayIsLoggedWithoutTheCauseChain() {

        AppSumoApiException failure = new AppSumoApiException(
                "The AppSumo authorization could not be completed.",
                "token",
                400,
                "invalid_request",
                new IllegalStateException(
                        "I/O error on POST request for "
                                + "\"https://appsumo.com/openid/token/\""
                                + ": {\"client_secret\":\"a-leaked-secret\"}"
                )
        );

        handler.handleAppSumoApiException(failure, request());

        String trace = capturedTrace();

        assertFalse(
                trace.contains("a-leaked-secret"),
                "The cause must not be logged: " + trace
        );
    }

    /**
     * A request for the log line of the handler.
     */
    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        request.setRequestURI("/api/appsumo/oauth/confirm");

        return request;
    }

    /**
     * The whole captured trace, which is what the log file holds.
     */
    private String capturedTrace() {

        List<ILoggingEvent> events = new ArrayList<>(appender.list);

        StringBuilder trace = new StringBuilder();

        for (ILoggingEvent event : events) {

            trace.append(event.getFormattedMessage())
                    .append('\n');

            IThrowableProxy throwable = event.getThrowableProxy();

            while (throwable != null) {

                trace.append(throwable.getClassName())
                        .append(": ")
                        .append(throwable.getMessage())
                        .append('\n');

                IThrowableProxy cause = throwable.getCause();

                if (cause == throwable) {
                    break;
                }

                throwable = cause;
            }
        }

        return trace.toString();
    }
}
