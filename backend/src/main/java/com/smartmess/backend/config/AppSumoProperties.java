package com.smartmess.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

/**
 * Configuration for the AppSumo licensing integration.
 *
 * <p>Every secret is environment backed and has no default value, so
 * the application cannot start a licensing feature with a missing or
 * empty secret. An empty secret is never an acceptable fallback.
 */
@Component
@ConfigurationProperties(prefix = "app.appsumo")
@Getter
@Setter
public class AppSumoProperties {

    /*
     * Enables the AppSumo licensing integration.
     *
     * The integration is disabled by default and must be explicitly
     * enabled. When it is disabled, no licensing component requires
     * a secret to be configured.
     */
    private boolean enabled = false;

    /*
     * The AppSumo private key used to verify webhook signatures and
     * sent as the licensing key to the AppSumo API.
     *
     * Environment backed. Never logged.
     */
    private String privateKey;

    /*
     * The base64 encoded AES-256 key used to encrypt license keys at
     * rest. Must decode to exactly 32 bytes.
     *
     * Environment backed. Never logged.
     */
    private String encryptionKey;

    /*
     * The secret used to compute the keyed HMAC-SHA256 lookup hash of
     * a license key.
     *
     * This is deliberately a separate secret from the encryption key,
     * so a lookup hash cannot be used to derive the encryption key.
     * Environment backed. Never logged.
     */
    private String lookupHashKey;

    /*
     * The OAuth client credentials from the AppSumo Partner Portal.
     * Environment backed. Never logged.
     */
    private String clientId;

    private String clientSecret;

    /*
     * The redirect URI registered in the AppSumo Partner Portal.
     *
     * The token exchange requires it to match exactly.
     */
    private String redirectUri;

    /*
     * The number of hours an issued OAuth state stays valid.
     */
    private int oauthStateExpirationMinutes = 15;

    private int connectTimeoutMillis = 5000;

    private int readTimeoutMillis = 10000;

    /*
     * The AppSumo OAuth token endpoint.
     *
     * The endpoint is a constant of the AppSumo OAuth contract. It
     * is configurable so that a test can point the client at a stub,
     * never so that a request can be sent to a caller supplied URL.
     */
    private String tokenUrl = "https://appsumo.com/openid/token/";

    /*
     * The AppSumo OAuth license endpoint.
     */
    private String licenseUrl =
            "https://appsumo.com/openid/license_key/";

    /*
     * The base URL of the AppSumo Licensing API v2.
     *
     * The API key of the Partner Portal is the same value as the
     * private key, so no separate credential is needed.
     */
    private String licensingApiBaseUrl =
            "https://api.licensing.appsumo.com/v2/";

    /*
     * The AppSumo product page a customer activates a license from.
     *
     * AppSumo initiates the OAuth redirect, so the partner never
     * constructs an authorization URL. The owner is sent to this
     * page instead, and AppSumo redirects back to the configured
     * redirect URI.
     */
    private String activationEntryUrl = "";

    /*
     * The minutes between the runs of the reconciliation sweep that
     * retries a reconciliation missed because the process stopped
     * between a commit and its after commit callback.
     */
    private int reconciliationSweepMinutes = 5;

    /*
     * The minutes between the runs of the sweep that clears the
     * staged license of an expired OAuth flow.
     */
    private int stagingSweepMinutes = 60;

    /*
     * Whether the Secure attribute is set on the OAuth ticket
     * cookie.
     *
     * The cookie must be Secure in production, because it is only
     * ever sent over HTTPS there. It is disabled for local
     * development, where the backend is reached over plain HTTP.
     */
    private boolean secureCookies = true;
}
