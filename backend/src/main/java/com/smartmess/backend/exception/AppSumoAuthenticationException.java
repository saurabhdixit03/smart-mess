package com.smartmess.backend.exception;

/**
 * An AppSumo webhook request that could not be authenticated.
 *
 * <p>The signature or the timestamp was invalid, or the AppSumo
 * integration is not configured. The request is rejected with HTTP
 * 401, which is distinct from a payload that could not be parsed
 * after a valid signature was verified.
 */
public class AppSumoAuthenticationException extends RuntimeException {

    public AppSumoAuthenticationException(String message) {
        super(message);
    }
}
