package com.smartmess.backend.exception;

/**
 * A call to the AppSumo API failed.
 *
 * <p>The message never contains an access token, a refresh token, a
 * client secret, a license key or a raw response body. The caller
 * therefore cannot accidentally leak a secret by returning this
 * exception's message to a client.
 *
 * <p>The failure is external, so the request that triggered it may
 * be retried. The HTTP status is deliberately not part of the
 * message, because the distinction between a rejected credential and
 * an unavailable service is not useful to a client and could be used
 * to probe the integration.
 */
public class AppSumoApiException extends RuntimeException {

    public AppSumoApiException(String message) {
        super(message);
    }

    public AppSumoApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
