package com.smartmess.backend.service;

/**
 * The calls Smart Mess makes to AppSumo.
 *
 * <p>Every method performs a network call and must be called outside
 * a database transaction. Holding a transaction open while waiting for
 * a third party would keep a connection and its locks busy for the
 * duration of the round trip.
 *
 * <p>No method returns, logs or exposes an access token, a refresh
 * token, a client secret or a raw response body.
 */
public interface AppSumoApiClient {

    /**
     * Exchanges an OAuth authorization code for an access token.
     *
     * <p>The code is single use. A code that was already exchanged is
     * rejected by AppSumo.
     *
     * @param code the authorization code from the redirect.
     * @return the token response.
     * @throws com.smartmess.backend.exception.AppSumoApiException
     *         when AppSumo rejects the exchange or cannot be reached.
     */
    AppSumoTokenResponse exchangeAuthorizationCode(String code);

    /**
     * Retrieves the license of the customer the access token belongs
     * to.
     *
     * @param accessToken the access token from the exchange.
     * @return the license response.
     * @throws com.smartmess.backend.exception.AppSumoApiException
     *         when AppSumo rejects the request or cannot be reached.
     */
    AppSumoLicenseResponse fetchLicense(String accessToken);

    /**
     * Retrieves the current state of one license from the Licensing
     * API.
     *
     * <p>This is the only documented source of the tier. The OAuth
     * license response does not carry one.
     *
     * @param licenseKey the complete license key.
     * @return the license details.
     * @throws com.smartmess.backend.exception.AppSumoApiException
     *         when AppSumo rejects the request or cannot be reached.
     */
    AppSumoLicenseDetails fetchLicenseDetails(String licenseKey);

    /**
     * The response of the OAuth token exchange.
     *
     * @param accessToken the bearer token.
     */
    record AppSumoTokenResponse(
            String accessToken,
            Integer expiresIn
    ) {
    }

    /**
     * The response of the OAuth license endpoint.
     *
     * @param licenseKey the complete license key.
     * @param status     the license status reported by AppSumo.
     */
    record AppSumoLicenseResponse(
            String licenseKey,
            String status
    ) {
    }

    /**
     * The state of one license, as reported by the Licensing API.
     *
     * @param licenseKey the complete license key.
     * @param status     the license status reported by AppSumo.
     * @param tier       the purchased tier, or null when AppSumo does
     *                   not report one.
     */
    record AppSumoLicenseDetails(
            String licenseKey,
            String status,
            Integer tier
    ) {
    }
}
