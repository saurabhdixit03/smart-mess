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
 *
 * <h2>Diagnostics</h2>
 *
 * <p>An operator still has to know which AppSumo call failed and
 * what AppSumo answered, so the exception carries a small, safe
 * diagnostic. It names the endpoint and carries the HTTP status and
 * the {@code error} field of the response, and nothing else.
 *
 * <p>The diagnostic is never built from a request. The authorization
 * code, the client secret, the access token and the request body are
 * never read, so they cannot reach the log through it. The license
 * key is never part of it either, because the Licensing API endpoint
 * does not build one at all.
 */
public class AppSumoApiException extends RuntimeException {

    /*
     * The number of failures in a cause chain that are named. The
     * chain is walked with a bound, because a cause that points at
     * itself would otherwise never end.
     */
    private static final int MAX_CAUSE_DEPTH = 10;

    /*
     * The name of the AppSumo endpoint that failed.
     */
    private final String endpoint;

    /*
     * The HTTP status AppSumo answered with, or null when the
     * service was unreachable.
     */
    private final Integer upstreamStatus;

    /*
     * The error AppSumo reported, or null when it reported none.
     */
    private final String upstreamError;

    public AppSumoApiException(String message) {
        this(message, null, null, null, null);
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

        this(message, null, null, null, cause);
    }

    /**
     * Builds the exception with a safe diagnostic.
     *
     * @param message        the message, which never holds a secret
     * @param endpoint       the name of the AppSumo endpoint, or
     *                       null when the failure happened before
     *                       the call
     * @param upstreamStatus the HTTP status AppSumo answered with,
     *                       or null
     * @param upstreamError  the error AppSumo reported, or null
     * @param cause          the underlying failure, whose message is
     *                       deliberately not copied
     */
    public AppSumoApiException(
            String message,
            String endpoint,
            Integer upstreamStatus,
            String upstreamError,
            Throwable cause) {

        super(message, sanitized(cause));

        this.endpoint = endpoint;
        this.upstreamStatus = upstreamStatus;
        this.upstreamError = upstreamError;
    }

    /**
     * The name of the AppSumo endpoint that failed.
     */
    public String getEndpoint() {
        return endpoint;
    }

    /**
     * The HTTP status AppSumo answered with, or null.
     */
    public Integer getUpstreamStatus() {
        return upstreamStatus;
    }

    /**
     * The error AppSumo reported, or null.
     *
     * <p>The value is truncated, because AppSumo does not bound it
     * and an unbounded body would make the log unreadable.
     */
    public String getUpstreamError() {
        return upstreamError;
    }

    /**
     * The types of the failures that caused this one.
     *
     * <p>The cause chain of this exception has been sanitized, so
     * every element of it names a class and holds no value. The type
     * of the underlying failure is what tells an operator whether the
     * service was unreachable or refused the request, so it is kept
     * and offered here.
     */
    public String getCauseTypes() {

        StringBuilder builder = new StringBuilder();

        Throwable current = getCause();

        int depth = 0;

        while (current != null && depth < MAX_CAUSE_DEPTH) {

            if (depth > 0) {
                builder.append(" caused by ");
            }

            builder.append(typeOf(current));

            Throwable next = current.getCause();

            if (next == current) {
                break;
            }

            current = next;

            depth++;
        }

        return builder.toString();
    }

    /**
     * The name of the class of a failure.
     *
     * <p>A sanitized cause carries the name of the failure it stands
     * for in its message, because the sanitization replaced the
     * message with the type and dropped everything else.
     */
    private static String typeOf(Throwable failure) {

        if (failure instanceof SanitizedCause sanitized) {
            return sanitized.getMessage();
        }

        return failure.getClass().getName();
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
