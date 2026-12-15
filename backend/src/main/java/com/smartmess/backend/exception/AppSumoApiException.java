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
 *
 * <p>The cause is deliberately <em>not</em> retained. The exception
 * of the underlying HTTP client puts the requested URI into its
 * message, and the URI of the Licensing API call holds the license
 * key in its path. The global exception handler prints the whole
 * cause chain, so a retained cause would put the license key into
 * the log of every outage of the licensing service. The type of the
 * failure is kept instead, because it is what tells an operator
 * whether the service was unreachable or refused the request.
 */
public class AppSumoApiException extends RuntimeException {

    public AppSumoApiException(String message) {
        super(message);
    }

    /**
     * Builds the exception without the cause, but with the type of
     * the underlying failure kept for the log.
     *
     * @param message the message, which never holds a secret
     * @param cause the underlying failure, whose message is
     *              deliberately not copied
     */
    public AppSumoApiException(
            String message,
            Throwable cause) {

        super(message, sanitized(cause));
    }

    /**
     * Keeps the cause, but without its message.
     *
     * <p>The type of the cause is safe, because it names a class and
     * not a value. The message of the cause is not, because it holds
     * the URI of the request.
     */
    private static Throwable sanitized(Throwable cause) {

        if (cause == null) {
            return null;
        }

        return new SanitizedCause(
                cause.getClass().getName(),
                cause.getCause() == null
                        ? null
                        : sanitized(cause.getCause())
        );
    }

    /**
     * A cause without a message.
     */
    private static final class SanitizedCause extends Exception {

        private SanitizedCause(
                String type,
                Throwable cause) {

            super(type, cause);
        }

        @Override
        public String getMessage() {
            return super.getMessage();
        }
    }
}
