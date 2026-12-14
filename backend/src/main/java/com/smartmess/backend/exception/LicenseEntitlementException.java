package com.smartmess.backend.exception;

/**
 * A feature that the licence of the mess does not allow.
 *
 * <p>The message is safe to return to a client. It names the feature
 * and tells the owner what to do, and it says nothing about the
 * licence of another mess or about the internals of the application.
 *
 * <p>It is deliberately not an
 * {@link org.springframework.security.access.AccessDeniedException}.
 * The generic refusal of that exception is right for a permission
 * problem, but a licence tier refusal is a commercial answer and the
 * owner has to be able to act on it.
 */
public class LicenseEntitlementException
        extends RuntimeException {

    public LicenseEntitlementException(String message) {
        super(message);
    }
}
