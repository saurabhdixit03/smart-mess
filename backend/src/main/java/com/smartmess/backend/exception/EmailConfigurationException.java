package com.smartmess.backend.exception;

/**
 * Signals that email delivery is not configured.
 *
 * <p>Email is an optional capability. A missing Brevo API key does not
 * stop the application from starting, but it does prevent any email
 * from being sent. Callers treat this like any other delivery failure:
 * the surrounding business operation still succeeds and the email is
 * reported as not delivered.
 *
 * <p>The message must never contain the API key or any other secret.
 */
public class EmailConfigurationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EmailConfigurationException(String message) {
        super(message);
    }

}
