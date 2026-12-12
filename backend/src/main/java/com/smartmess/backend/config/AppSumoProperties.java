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
}
