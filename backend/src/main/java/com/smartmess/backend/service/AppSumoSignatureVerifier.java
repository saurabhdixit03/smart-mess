package com.smartmess.backend.service;

/**
 * Verifies the signature of an incoming AppSumo webhook request.
 *
 * <p>AppSumo signs every webhook request with an HMAC-SHA256 over the
 * timestamp header concatenated with the exact raw request body:
 *
 * <pre>
 * message   = X-Appsumo-Timestamp + raw request body
 * signature = lowercase_hex(HMAC_SHA256(key = private key, message))
 * </pre>
 *
 * <p>The raw request body must be the exact bytes AppSumo sent. It
 * must be read before the body is parsed into JSON, because
 * re-serializing a parsed body can change spacing, key ordering or
 * escaping and break the match.
 */
public interface AppSumoSignatureVerifier {

    /**
     * Verifies an incoming AppSumo webhook request.
     *
     * @param rawBody    the exact bytes of the request body, as
     *                   received. Must not be a re-serialized form
     *                   of a parsed body.
     * @param timestamp  the value of the X-Appsumo-Timestamp header,
     *                   in milliseconds since the Unix epoch.
     * @param signature  the value of the X-Appsumo-Signature header,
     *                   as lowercase hexadecimal.
     * @return true when the request is authentic and fresh.
     */
    boolean verify(
            byte[] rawBody,
            String timestamp,
            String signature);
}
