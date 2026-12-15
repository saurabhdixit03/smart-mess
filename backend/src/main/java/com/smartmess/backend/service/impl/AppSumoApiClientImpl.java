package com.smartmess.backend.service.impl;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.exception.AppSumoApiException;
import com.smartmess.backend.service.AppSumoApiClient;

/**
 * The AppSumo API client.
 *
 * <p>Every endpoint is a constant of the AppSumo contract. No
 * caller supplied URL is ever fetched, so the client cannot be used
 * to reach an internal host. A license key is validated as a UUID
 * before it is placed in a path, so it cannot escape the endpoint
 * either.
 *
 * <p>The configured redirect URI is always the one that is sent.
 * A redirect URI supplied by a request would let a caller exchange a
 * code against a different redirect, so it is never read from the
 * request.
 *
 * <p>A failure never carries the access token, the client secret, the
 * code or the response body. The message is deliberately generic, and
 * the cause is kept for the log without being returned to a client.
 */
@Service
public class AppSumoApiClientImpl implements AppSumoApiClient {

    private static final String LICENSE_KEY_FORMAT =
            "The AppSumo license key is not valid.";

    /*
     * The names of the AppSumo endpoints, as they appear in a log.
     *
     * <p>They name the endpoint and nothing else. A URL is never
     * logged, because the URL of the Licensing API call holds the
     * license key in its path, and the URL of the license call holds
     * the access token in its query.
     */
    private static final String TOKEN_ENDPOINT = "token";
    private static final String LICENSE_ENDPOINT = "license";
    private static final String LICENSING_ENDPOINT = "licensing";

    /*
     * The number of characters of an upstream error that are kept.
     *
     * <p>AppSumo does not bound the length of the error, and an
     * unbounded value would make the log unreadable.
     */
    private static final int MAX_UPSTREAM_ERROR_LENGTH = 200;

    private final AppSumoProperties properties;

    private final ObjectMapper objectMapper;

    private final RestClient.Builder restClientBuilder;

    public AppSumoApiClientImpl(
            AppSumoProperties properties,
            ObjectMapper objectMapper,
            RestClient.Builder restClientBuilder) {

        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClientBuilder = restClientBuilder;
    }

    @Override
    public AppSumoTokenResponse exchangeAuthorizationCode(
            String code) {

        requireEnabled();

        if (code == null || code.isBlank()) {
            throw new AppSumoApiException(
                    "The AppSumo authorization code is missing."
            );
        }

        requireClientCredentials();

        Map<String, Object> body = new HashMap<>();

        body.put("client_id", properties.getClientId());
        body.put("client_secret", properties.getClientSecret());
        body.put("code", code);
        body.put("redirect_uri", properties.getRedirectUri());
        body.put("grant_type", "authorization_code");

        JsonNode response = post(
                properties.getTokenUrl(),
                body,
                "The AppSumo authorization could not be completed."
        );

        String accessToken = text(response, "access_token");

        if (accessToken == null || accessToken.isBlank()) {
            throw new AppSumoApiException(
                    "The AppSumo authorization could not be completed."
            );
        }

        Integer expiresIn = integer(response, "expires_in");

        return new AppSumoTokenResponse(accessToken, expiresIn);
    }

    @Override
    public AppSumoLicenseResponse fetchLicense(String accessToken) {

        requireEnabled();

        if (accessToken == null || accessToken.isBlank()) {
            throw new AppSumoApiException(
                    "The AppSumo access token is missing."
            );
        }

        RestClient client = buildClient();

        JsonNode response;

        try {
            response = client.get()
                    .uri(licenseUri(accessToken))
                    .retrieve()
                    .body(JsonNode.class);

        } catch (RestClientResponseException exception) {
            /*
             * The endpoint is named, so that an operator can tell the
             * license retrieval apart from the token exchange. The
             * URL is never part of the diagnostic, because it holds
             * the access token in its query.
             */
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved.",
                    LICENSE_ENDPOINT,
                    exception.getStatusCode().value(),
                    safeUpstreamError(exception),
                    exception
            );

        } catch (RestClientException exception) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved.",
                    LICENSE_ENDPOINT,
                    null,
                    null,
                    exception
            );
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved.",
                    LICENSE_ENDPOINT,
                    null,
                    null,
                    null
            );
        }

        String licenseKey = text(response, "license_key");

        if (licenseKey == null || licenseKey.isBlank()) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved.",
                    LICENSE_ENDPOINT,
                    null,
                    null,
                    null
            );
        }

        return new AppSumoLicenseResponse(
                licenseKey,
                text(response, "status")
        );
    }

    @Override
    public AppSumoLicenseDetails fetchLicenseDetails(
            String licenseKey) {

        requireEnabled();

        requireLicenseKey(licenseKey);

        RestClient client = buildClient();

        JsonNode response;

        try {
            response = client.get()
                    .uri(licensingLicenseUri(licenseKey))
                    .header(
                            "X-AppSumo-Licensing-Key",
                            properties.getPrivateKey()
                    )
                    .retrieve()
                    .body(JsonNode.class);

        } catch (RestClientResponseException exception) {
            /*
             * The status is kept, because it tells an operator
             * whether the service refused the request or was
             * unreachable. The upstream error is not read, because
             * the response of the Licensing API may echo the license
             * key that the request carried in its path.
             */
            throw new AppSumoApiException(
                    "The AppSumo license details could not be "
                            + "retrieved.",
                    LICENSING_ENDPOINT,
                    exception.getStatusCode().value(),
                    null,
                    exception
            );

        } catch (RestClientException exception) {
            throw new AppSumoApiException(
                    "The AppSumo license details could not be "
                            + "retrieved.",
                    LICENSING_ENDPOINT,
                    null,
                    null,
                    exception
            );
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(
                    "The AppSumo license details could not be "
                            + "retrieved.",
                    LICENSING_ENDPOINT,
                    null,
                    null,
                    null
            );
        }

        return new AppSumoLicenseDetails(
                text(response, "license_key"),
                text(response, "status"),
                integer(response, "tier")
        );
    }

    /**
     * Builds the URI of the OAuth license endpoint.
     *
     * <p>The access token is encoded, so a token that contains a
     * reserved character cannot alter the query.
     */
    private URI licenseUri(String accessToken) {

        return URI.create(
                properties.getLicenseUrl()
                        + "?access_token="
                        + URLEncoder.encode(
                                accessToken,
                                StandardCharsets.UTF_8)
        );
    }

    /**
     * Builds the URI of one license in the Licensing API.
     *
     * <p>The license key is a UUID by the time it reaches this
     * method, so it needs no further encoding.
     */
    private URI licensingLicenseUri(String licenseKey) {

        String base = properties.getLicensingApiBaseUrl();

        if (!base.endsWith("/")) {
            base = base + "/";
        }

        return URI.create(
                base + "licenses/" + licenseKey.trim()
        );
    }

    /**
     * Posts a JSON body and returns the parsed response.
     *
     * <p>The endpoint is named in the diagnostic of a failure, so
     * that an operator can tell the token exchange apart from the
     * license retrieval. The request is never part of the
     * diagnostic.
     */
    private JsonNode post(
            String url,
            Map<String, Object> body,
            String failureMessage) {

        RestClient client = buildClient();

        JsonNode response;

        try {
            response = client.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

        } catch (RestClientResponseException exception) {
            throw new AppSumoApiException(
                    failureMessage,
                    TOKEN_ENDPOINT,
                    exception.getStatusCode().value(),
                    safeUpstreamError(exception),
                    exception
            );

        } catch (RestClientException exception) {
            throw new AppSumoApiException(
                    failureMessage,
                    TOKEN_ENDPOINT,
                    null,
                    null,
                    exception
            );
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(
                    failureMessage,
                    TOKEN_ENDPOINT,
                    null,
                    null,
                    null
            );
        }

        return response;
    }

    /**
     * Reads the error AppSumo reported, and nothing else.
     *
     * <p>Only the {@code error} field of the response body is read.
     * The body of the token endpoint carries the tokens of a
     * successful exchange, so no other field is ever touched.
     *
     * <p>The value is truncated, because AppSumo does not bound it.
     */
    private String safeUpstreamError(
            RestClientResponseException exception) {

        String body;

        try {
            body = exception.getResponseBodyAsString();

        } catch (RuntimeException ignored) {
            return null;
        }

        if (body == null || body.isBlank()) {
            return null;
        }

        JsonNode root;

        try {
            root = objectMapper.readTree(body);

        } catch (Exception ignored) {
            /*
             * The body is not JSON. It is not logged, because it may
             * hold anything AppSumo chose to send.
             */
            return null;
        }

        if (root == null || !root.isObject()) {
            return null;
        }

        String error = text(root, "error");

        if (error == null || error.isBlank()) {
            return null;
        }

        if (error.length() > MAX_UPSTREAM_ERROR_LENGTH) {
            error = error.substring(0, MAX_UPSTREAM_ERROR_LENGTH);
        }

        return error;
    }

    private RestClient buildClient() {

        SimpleClientHttpRequestFactory requestFactory =
                new SimpleClientHttpRequestFactory();

        requestFactory.setConnectTimeout(
                properties.getConnectTimeoutMillis()
        );

        requestFactory.setReadTimeout(
                properties.getReadTimeoutMillis()
        );

        return restClientBuilder
                .clone()
                .requestFactory(requestFactory)
                .build();
    }

    private void requireEnabled() {

        if (!properties.isEnabled()) {
            throw new AppSumoApiException(
                    "The AppSumo licensing integration is not enabled."
            );
        }
    }

    private void requireClientCredentials() {

        if (isBlank(properties.getClientId())
                || isBlank(properties.getClientSecret())
                || isBlank(properties.getRedirectUri())) {

            throw new AppSumoApiException(
                    "The AppSumo OAuth configuration is incomplete."
            );
        }
    }

    /**
     * Validates the license key before it is placed in a path.
     *
     * <p>AppSumo issues license keys as UUIDs. Accepting only that
     * form means a key can never carry a path separator or a
     * traversal sequence into the request.
     */
    private void requireLicenseKey(String licenseKey) {

        if (isBlank(licenseKey)) {
            throw new AppSumoApiException(LICENSE_KEY_FORMAT);
        }

        try {
            UUID.fromString(licenseKey.trim());

        } catch (IllegalArgumentException exception) {
            throw new AppSumoApiException(LICENSE_KEY_FORMAT, exception);
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String text(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null || value.isNull() || !value.isValueNode()) {
            return null;
        }

        return value.asText();
    }

    private Integer integer(JsonNode root, String field) {

        JsonNode value = root.get(field);

        if (value == null || value.isNull() || !value.isNumber()) {
            return null;
        }

        return value.asInt();
    }
}
