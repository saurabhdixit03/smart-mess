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

        } catch (RestClientException exception) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved.",
                    exception
            );
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved."
            );
        }

        String licenseKey = text(response, "license_key");

        if (licenseKey == null || licenseKey.isBlank()) {
            throw new AppSumoApiException(
                    "The AppSumo license could not be retrieved."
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

        } catch (RestClientException exception) {
            throw new AppSumoApiException(
                    "The AppSumo license details could not be "
                            + "retrieved.",
                    exception
            );
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(
                    "The AppSumo license details could not be "
                            + "retrieved."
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

        } catch (RestClientException exception) {
            throw new AppSumoApiException(failureMessage, exception);
        }

        if (response == null || !response.isObject()) {
            throw new AppSumoApiException(failureMessage);
        }

        return response;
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
