package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.exception.AppSumoApiException;
import com.smartmess.backend.service.AppSumoApiClient;

/**
 * Contract tests for {@link AppSumoApiClientImpl}.
 *
 * <p>Requests are served by a local HTTP server. The client request
 * factory rewrites the target URI so that a request never leaves the
 * machine and never reaches AppSumo.
 *
 * <p>The tests pin the documented AppSumo contract: the exact token
 * exchange request, the license retrieval request, the Licensing API
 * request, and the behaviour when AppSumo fails.
 */
class AppSumoApiClientImplTest {

    private static final String LICENSE_KEY =
            "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a";

    private static final String REDIRECT_URI =
            "https://api.smartmess.app/api/appsumo/oauth/callback";

    private static final String ACCESS_TOKEN =
            "an-access-token-that-must-never-be-logged";

    private HttpServerStub appSumo;

    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<String> capturedMethod =
            new AtomicReference<>();
    private final AtomicReference<String> capturedPath =
            new AtomicReference<>();
    private final AtomicReference<String> capturedQuery =
            new AtomicReference<>();
    private final AtomicReference<String> capturedBody =
            new AtomicReference<>();
    private final AtomicReference<String> capturedLicensingKey =
            new AtomicReference<>();

    private String responseBody = "{}";
    private int responseStatus = 200;

    @BeforeEach
    void startAppSumo() throws IOException {

        appSumo = new HttpServerStub();

        appSumo.start(exchange -> {

            requestCount.incrementAndGet();

            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(
                    exchange.getRequestURI().getPath()
            );
            capturedQuery.set(
                    exchange.getRequestURI().getRawQuery()
            );
            capturedLicensingKey.set(
                    exchange.getRequestHeaders().getFirst(
                            "X-AppSumo-Licensing-Key"
                    )
            );

            byte[] requestBody = exchange.getRequestBody()
                    .readAllBytes();

            capturedBody.set(
                    new String(requestBody, StandardCharsets.UTF_8)
            );

            byte[] response = responseBody
                    .getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().add(
                    "Content-Type",
                    "application/json"
            );

            exchange.sendResponseHeaders(
                    responseStatus,
                    response.length
            );

            try (OutputStream body = exchange.getResponseBody()) {
                body.write(response);
            }
        });
    }

    @AfterEach
    void stopAppSumo() {

        if (appSumo != null) {
            appSumo.stop();
        }
    }

    private AppSumoApiClient client() {

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setClientId("client-id");
        properties.setClientSecret("client-secret");
        properties.setRedirectUri(REDIRECT_URI);
        properties.setPrivateKey("private-key");
        properties.setTokenUrl(appSumo.baseUrl("/openid/token/"));
        properties.setLicenseUrl(
                appSumo.baseUrl("/openid/license_key/")
        );
        properties.setLicensingApiBaseUrl(
                appSumo.baseUrl("/v2/")
        );

        return new AppSumoApiClientImpl(
                properties,
                new ObjectMapper(),
                RestClient.builder()
                        .requestFactory(localFactory())
        );
    }

    /**
     * Rewrites every request to the local stub, preserving the path
     * and the query so that the request that reaches the server is
     * the request that would have reached AppSumo.
     */
    private ClientHttpRequestFactory localFactory() {

        ClientHttpRequestFactory delegate =
                new SimpleClientHttpRequestFactory();

        int port = appSumo.port();

        return new ClientHttpRequestFactory() {

            @Override
            public ClientHttpRequest createRequest(
                    URI uri,
                    org.springframework.http.HttpMethod method)
                    throws IOException {

                String query = uri.getRawQuery();

                URI local = URI.create(
                        "http://127.0.0.1:" + port + uri.getRawPath()
                                + (query == null ? "" : "?" + query)
                );

                return delegate.createRequest(local, method);
            }
        };
    }

    @Test
    void theTokenExchangeSendsTheDocumentedRequest() {

        responseBody = """
                {
                  "access_token": "an-access-token",
                  "token_type": "bearer",
                  "expires_in": 3600,
                  "refresh_token": "a-refresh-token"
                }
                """;

        AppSumoApiClient.AppSumoTokenResponse response =
                client().exchangeAuthorizationCode("a-code");

        assertEquals(
                "POST",
                capturedMethod.get(),
                "The token endpoint is a POST."
        );

        assertEquals(
                "/openid/token/",
                capturedPath.get(),
                "The token endpoint path must be exact."
        );

        JsonNode body = parse(capturedBody.get());

        assertEquals(
                "client-id",
                body.get("client_id").asText(),
                "The client id must be sent."
        );

        assertEquals(
                "client-secret",
                body.get("client_secret").asText(),
                "The client secret must be sent."
        );

        assertEquals(
                "a-code",
                body.get("code").asText(),
                "The authorization code must be sent."
        );

        assertEquals(
                REDIRECT_URI,
                body.get("redirect_uri").asText(),
                "The configured redirect URI must be sent."
        );

        assertEquals(
                "authorization_code",
                body.get("grant_type").asText(),
                "The grant type must be the documented constant."
        );

        assertEquals(
                "an-access-token",
                response.accessToken(),
                "The access token must be returned."
        );

        assertEquals(
                Integer.valueOf(3600),
                response.expiresIn(),
                "The expiry must be returned."
        );
    }

    @Test
    void theLicenseRequestSendsTheAccessTokenAsAQueryParameter() {

        responseBody = """
                {
                  "license_key": "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a",
                  "status": "active",
                  "scopes": ["read_license"]
                }
                """;

        AppSumoApiClient.AppSumoLicenseResponse response =
                client().fetchLicense("an-access-token");

        assertEquals(
                "GET",
                capturedMethod.get(),
                "The license endpoint is a GET."
        );

        assertEquals(
                "/openid/license_key/",
                capturedPath.get(),
                "The license endpoint path must be exact."
        );

        assertEquals(
                "access_token=an-access-token",
                capturedQuery.get(),
                "The access token must be sent as a query parameter."
        );

        assertEquals(
                LICENSE_KEY,
                response.licenseKey(),
                "The license key must be returned."
        );

        assertEquals(
                "active",
                response.status(),
                "The status must be returned."
        );
    }

    @Test
    void theLicensingApiRequestSendsTheApiKeyAndReadsTheTier() {

        responseBody = """
                {
                  "license_key": "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a",
                  "status": "active",
                  "tier": 2,
                  "created_at": "2022-04-20T20:59:53.796937Z"
                }
                """;

        AppSumoApiClient.AppSumoLicenseDetails response =
                client().fetchLicenseDetails(LICENSE_KEY);

        assertEquals(
                "GET",
                capturedMethod.get(),
                "The licensing endpoint is a GET."
        );

        assertEquals(
                "/v2/licenses/" + LICENSE_KEY,
                capturedPath.get(),
                "The licensing endpoint path must be exact."
        );

        assertEquals(
                "private-key",
                capturedLicensingKey.get(),
                "The API key header must be sent. The API key of the "
                        + "Partner Portal is the private key."
        );

        assertEquals(
                Integer.valueOf(2),
                response.tier(),
                "The tier must be read from the licensing response."
        );

        assertEquals(
                "active",
                response.status(),
                "The status must be read from the licensing response."
        );
    }

    @Test
    void aLicenseKeyThatIsNotAUuidIsRejectedBeforeARequestIsMade() {

        AppSumoApiClient client = client();

        assertThrows(
                AppSumoApiException.class,
                () -> client.fetchLicenseDetails("../../etc/passwd")
        );

        assertEquals(
                0,
                requestCount.get(),
                "No request may be made for a license key that is not "
                        + "a UUID."
        );
    }

    @Test
    void aBlankLicenseKeyIsRejectedBeforeARequestIsMade() {

        AppSumoApiClient client = client();

        assertThrows(
                AppSumoApiException.class,
                () -> client.fetchLicenseDetails("  ")
        );

        assertEquals(
                0,
                requestCount.get(),
                "No request may be made for a blank license key."
        );
    }

    @Test
    void aRejectedExchangeFailsWithoutLeakingTheSecret() {

        responseStatus = 403;
        responseBody = """
                {"error": "invalid_grant"}
                """;

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertFalse(
                exception.getMessage().contains("client-secret"),
                "The message must not contain the client secret."
        );

        assertFalse(
                exception.getMessage().contains("a-code"),
                "The message must not contain the authorization code."
        );

        assertFalse(
                exception.getMessage().contains("invalid_grant"),
                "The message must not contain the raw response body."
        );
    }

    @Test
    void aRejectedLicenseRequestFailsWithoutLeakingTheToken() {

        responseStatus = 401;
        responseBody = "{}";

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicense("an-access-token")
        );

        assertFalse(
                exception.getMessage().contains("an-access-token"),
                "The message must not contain the access token."
        );
    }

    /**
     * The diagnostic has to name the endpoint that failed, so that
     * an operator can tell the token exchange apart from the license
     * retrieval.
     */
    @Test
    void theDiagnosticNamesTheEndpointThatFailed() {

        responseStatus = 400;
        responseBody = """
                {"error": "invalid_request"}
                """;

        AppSumoApiException tokenFailure = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                "token",
                tokenFailure.getEndpoint(),
                "The token exchange must be named."
        );

        AppSumoApiException licenseFailure = assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicense("an-access-token")
        );

        assertEquals(
                "license",
                licenseFailure.getEndpoint(),
                "The license retrieval must be named."
        );

        AppSumoApiException licensingFailure = assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicenseDetails(LICENSE_KEY)
        );

        assertEquals(
                "licensing",
                licensingFailure.getEndpoint(),
                "The Licensing API call must be named."
        );
    }

    /**
     * The diagnostic carries the status AppSumo answered with, so
     * that an operator can tell a refusal from an outage.
     */
    @Test
    void theDiagnosticCarriesTheUpstreamStatus() {

        responseStatus = 400;
        responseBody = """
                {"error": "invalid_request"}
                """;

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                Integer.valueOf(400),
                exception.getUpstreamStatus(),
                "The status AppSumo answered with must be kept."
        );
    }

    /**
     * The diagnostic carries the error AppSumo reported, because it
     * names the cause. It is the only field of the response body
     * that is read.
     */
    @Test
    void theDiagnosticCarriesTheUpstreamError() {

        responseStatus = 400;
        responseBody = """
                {"error": "invalid_request", "detail": "a detail"}
                """;

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                "invalid_request",
                exception.getUpstreamError(),
                "The error AppSumo reported must be kept."
        );
    }

    /**
     * The diagnostic must never carry a secret. It is built from the
     * response of the token endpoint, which holds the tokens of a
     * successful exchange, so only the error field is read.
     */
    @Test
    void theDiagnosticNeverCarriesASecret() {

        responseStatus = 400;
        responseBody = """
                {"error": "invalid_request",
                 "access_token": "a-leaked-token",
                 "refresh_token": "a-leaked-refresh-token",
                 "client_secret": "a-leaked-secret"}
                """;

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        String diagnostic = exception.getUpstreamError();

        assertFalse(
                diagnostic.contains("a-leaked-token"),
                "The diagnostic must not carry the access token."
        );

        assertFalse(
                diagnostic.contains("a-leaked-refresh-token"),
                "The diagnostic must not carry the refresh token."
        );

        assertFalse(
                diagnostic.contains("a-leaked-secret"),
                "The diagnostic must not carry the client secret."
        );
    }

    /**
     * The diagnostic of the Licensing API call must not carry the
     * upstream error, because the response of that endpoint may echo
     * the license key that the request carried in its path.
     */
    @Test
    void theLicensingDiagnosticNeverCarriesTheUpstreamError() {

        responseStatus = 400;
        responseBody = """
                {"error": "invalid license key " + LICENSE_KEY}
                """;

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicenseDetails(LICENSE_KEY)
        );

        assertNull(
                exception.getUpstreamError(),
                "The Licensing API must not report an upstream error, "
                        + "because it may echo the license key."
        );

        assertFalse(
                String.valueOf(exception.getUpstreamError())
                        .contains(LICENSE_KEY),
                "The license key must never reach the diagnostic."
        );
    }

    /**
     * A body that is not JSON is never logged, because AppSumo may
     * have sent anything.
     */
    @Test
    void aNonJsonUpstreamBodyProducesNoError() {

        responseStatus = 400;
        responseBody = "a plain text failure";

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertNull(
                exception.getUpstreamError(),
                "A body that is not JSON must not be reported."
        );

        assertEquals(
                Integer.valueOf(400),
                exception.getUpstreamStatus(),
                "The status must still be reported."
        );
    }

    /**
     * An unbounded error is truncated, so that the log stays
     * readable.
     */
    @Test
    void aLongUpstreamErrorIsTruncated() {

        responseStatus = 400;
        responseBody = """
                {"error": "%s"}
                """.formatted("e".repeat(500));

        AppSumoApiException exception = assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                200,
                exception.getUpstreamError().length(),
                "The error must be truncated."
        );
    }

    @Test
    void aMalformedResponseFails() {

        responseBody = "not json at all";

        assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );
    }

    @Test
    void aResponseWithoutAnAccessTokenFails() {

        responseBody = "{\"token_type\": \"bearer\"}";

        assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("a-code")
        );
    }

    @Test
    void aResponseWithoutALicenseKeyFails() {

        responseBody = "{\"status\": \"active\"}";

        assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicense("an-access-token")
        );
    }

    @Test
    void aMissingAuthorizationCodeFailsBeforeARequestIsMade() {

        assertThrows(
                AppSumoApiException.class,
                () -> client().exchangeAuthorizationCode("  ")
        );

        assertEquals(
                0,
                requestCount.get(),
                "No request may be made without a code."
        );
    }

    @Test
    void aDisabledIntegrationFailsBeforeARequestIsMade() {

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(false);

        AppSumoApiClient client = new AppSumoApiClientImpl(
                properties,
                new ObjectMapper(),
                RestClient.builder()
        );

        assertThrows(
                AppSumoApiException.class,
                () -> client.exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                0,
                requestCount.get(),
                "No request may be made when the integration is off."
        );
    }

    @Test
    void anIncompleteOAuthConfigurationFailsBeforeARequestIsMade() {

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setClientId("client-id");
        properties.setClientSecret("");
        properties.setRedirectUri(REDIRECT_URI);

        AppSumoApiClient client = new AppSumoApiClientImpl(
                properties,
                new ObjectMapper(),
                RestClient.builder()
        );

        assertThrows(
                AppSumoApiException.class,
                () -> client.exchangeAuthorizationCode("a-code")
        );

        assertEquals(
                0,
                requestCount.get(),
                "No request may be made without a complete configuration."
        );
    }

    @Test
    void theLicenseDetailsReportNoTierWhenAppSumoReportsNone() {

        responseBody = """
                {
                  "license_key": "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a",
                  "status": "inactive"
                }
                """;

        AppSumoApiClient.AppSumoLicenseDetails response =
                client().fetchLicenseDetails(LICENSE_KEY);

        assertNull(
                response.tier(),
                "A missing tier must be reported as absent, not as zero."
        );
    }

    /**
     * The cause of a failed call must not carry the license key.
     *
     * <p>The license key travels in the path of the Licensing API
     * request, and the underlying HTTP exception puts the requested
     * URI into its message. The cause is retained so that the
     * failure can be diagnosed, but it must not be able to leak the
     * key into a log, because the global exception handler prints the
     * whole cause chain.
     */
    @Test
    void aFailedLicensingCallDoesNotCarryTheLicenseKeyInItsCause() {

        responseStatus = 404;
        responseBody = """
                {
                  "message": "not found"
                }
                """;

        AppSumoApiException failure = assertThrows(
                AppSumoApiException.class,
                () -> client().fetchLicenseDetails(LICENSE_KEY),
                "A failed licensing call must be reported as an AppSumo "
                        + "API failure."
        );

        StringBuilder chain = new StringBuilder();

        Throwable current = failure;

        while (current != null) {

            if (current.getMessage() != null) {
                chain.append(current.getMessage()).append('\n');
            }

            Throwable cause = current.getCause();

            if (cause == current) {
                break;
            }

            current = cause;
        }

        assertFalse(
                chain.toString().contains(LICENSE_KEY),
                "The license key must not appear anywhere in the cause "
                        + "chain of a failed call, because the global "
                        + "exception handler logs it. The chain was: "
                        + chain
        );
    }

    /**
     * The cause of an unreachable AppSumo must not carry the license
     * key.
     *
     * <p>When the service cannot be reached, the underlying HTTP
     * exception puts the requested URI into its message. The URI of
     * the Licensing API call holds the license key in its path, so
     * the cause would carry the key into the global exception
     * handler, which logs the whole chain.
     */
    @Test
    void anUnreachableAppSumoDoesNotCarryTheLicenseKeyInItsCause() {

        int port = appSumo.port();

        appSumo.stop();

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setClientId("client-id");
        properties.setClientSecret("client-secret");
        properties.setRedirectUri(REDIRECT_URI);
        properties.setPrivateKey("private-key");
        properties.setLicensingApiBaseUrl(
                "http://127.0.0.1:" + port + "/v2/"
        );

        AppSumoApiClient client = new AppSumoApiClientImpl(
                properties,
                new ObjectMapper(),
                RestClient.builder()
                        .requestFactory(localFactory())
        );

        AppSumoApiException failure = assertThrows(
                AppSumoApiException.class,
                () -> client.fetchLicenseDetails(LICENSE_KEY),
                "An unreachable AppSumo must be reported as an AppSumo "
                        + "API failure."
        );

        StringBuilder chain = new StringBuilder();

        Throwable current = failure;

        while (current != null) {

            if (current.getMessage() != null) {
                chain.append(current.getMessage()).append('\n');
            }

            Throwable cause = current.getCause();

            if (cause == current) {
                break;
            }

            current = cause;
        }

        assertFalse(
                chain.toString().contains(LICENSE_KEY),
                "The license key must not appear anywhere in the cause "
                        + "chain of an unreachable service, because the "
                        + "global exception handler logs it. The chain "
                        + "was: " + chain
        );
    }

    /**
     * The cause of an unreachable AppSumo must not carry the access
     * token.
     *
     * <p>The token travels in the query of the OAuth license
     * endpoint, and the underlying HTTP exception puts the requested
     * URI into its message.
     */
    @Test
    void anUnreachableAppSumoDoesNotCarryTheAccessTokenInItsCause() {

        int port = appSumo.port();

        appSumo.stop();

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setClientId("client-id");
        properties.setClientSecret("client-secret");
        properties.setRedirectUri(REDIRECT_URI);
        properties.setLicenseUrl(
                "http://127.0.0.1:" + port + "/openid/license_key/"
        );

        AppSumoApiClient client = new AppSumoApiClientImpl(
                properties,
                new ObjectMapper(),
                RestClient.builder()
                        .requestFactory(localFactory())
        );

        AppSumoApiException failure = assertThrows(
                AppSumoApiException.class,
                () -> client.fetchLicense(ACCESS_TOKEN),
                "An unreachable AppSumo must be reported as an AppSumo "
                        + "API failure."
        );

        StringBuilder chain = new StringBuilder();

        Throwable current = failure;

        while (current != null) {

            if (current.getMessage() != null) {
                chain.append(current.getMessage()).append('\n');
            }

            Throwable cause = current.getCause();

            if (cause == current) {
                break;
            }

            current = cause;
        }

        assertFalse(
                chain.toString().contains(ACCESS_TOKEN),
                "The access token must not appear anywhere in the cause "
                        + "chain, because the global exception handler "
                        + "logs it. The chain was: " + chain
        );
    }

    private JsonNode parse(String body) {

        try {
            return new ObjectMapper().readTree(body);

        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * A local HTTP server that stands in for AppSumo.
     */
    private static final class HttpServerStub {

        private com.sun.net.httpserver.HttpServer server;

        void start(
                com.sun.net.httpserver.HttpHandler handler)
                throws IOException {

            server = com.sun.net.httpserver.HttpServer.create(
                    new InetSocketAddress("127.0.0.1", 0),
                    0
            );

            server.createContext("/", handler);
            server.start();
        }

        int port() {
            return server.getAddress().getPort();
        }

        String baseUrl(String path) {
            return "http://127.0.0.1:" + port() + path;
        }

        void stop() {
            if (server != null) {
                server.stop(0);
            }
        }
    }
}
