package com.smartmess.backend.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.service.AppSumoSignatureVerifier;

/**
 * Verifies AppSumo webhook signatures.
 *
 * <p>The signed message is the timestamp header value concatenated
 * directly with the raw request body, with nothing between them. The
 * resulting HMAC-SHA256 is encoded as lowercase hexadecimal and
 * compared against the received signature with a constant-time
 * comparison.
 *
 * <p>The timestamp must be within five minutes of the server clock in
 * either direction. The boundary is inclusive, so a timestamp exactly
 * 300000 milliseconds old is still accepted and one millisecond
 * further is rejected.
 *
 * <p>Verification fails closed. When the integration is disabled, or
 * the webhook private key is missing, every request is rejected
 * rather than accepted without a signature check.
 *
 * <p>The private key, the received signature and the raw request body
 * are never logged.
 */
@Service
public class AppSumoSignatureVerifierImpl
        implements AppSumoSignatureVerifier {

    /*
     * The documented tolerance of the AppSumo timestamp header, in
     * milliseconds. The boundary is inclusive in both directions.
     */
    public static final long TIMESTAMP_TOLERANCE_MILLIS = 300_000L;

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /*
     * A SHA-256 HMAC produces 32 bytes, which is 64 hexadecimal
     * characters.
     */
    private static final int SIGNATURE_LENGTH_HEX = 64;

    /*
     * A millisecond epoch timestamp is 13 digits at the time of
     * writing. The bound only exists to reject an absurd header
     * before it is parsed.
     */
    private static final int MAX_TIMESTAMP_LENGTH = 20;

    private final AppSumoProperties properties;

    private final Clock clock;

    public AppSumoSignatureVerifierImpl(
            AppSumoProperties properties,
            Clock clock) {

        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public boolean verify(
            byte[] rawBody,
            String timestamp,
            String signature) {

        if (!properties.isEnabled()) {
            return false;
        }

        if (isBlank(properties.getPrivateKey())) {

            /*
             * An empty key is a key anyone can sign with. Verification
             * must fail rather than accept an unsigned request.
             */
            return false;
        }

        if (rawBody == null
                || isBlank(timestamp)
                || isBlank(signature)) {

            return false;
        }

        if (timestamp.length() > MAX_TIMESTAMP_LENGTH
                || signature.length() != SIGNATURE_LENGTH_HEX) {

            return false;
        }

        Long timestampMillis = parseTimestamp(timestamp);

        if (timestampMillis == null) {
            return false;
        }

        if (!isWithinTolerance(timestampMillis)) {
            return false;
        }

        byte[] received = decodeHex(signature);

        if (received == null) {
            return false;
        }

        byte[] expected = sign(
                properties.getPrivateKey(),
                timestamp,
                rawBody
        );

        /*
         * MessageDigest.isEqual compares the two arrays in constant
         * time, so the comparison does not leak how many leading
         * bytes matched.
         */
        return MessageDigest.isEqual(expected, received);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * Checks that the timestamp is within the documented tolerance of
     * the server clock in either direction.
     *
     * <p>The boundary is inclusive: a difference of exactly
     * 300000 milliseconds is accepted.
     */
    private boolean isWithinTolerance(long timestampMillis) {

        long now = clock.millis();

        long difference = Math.abs(now - timestampMillis);

        return difference <= TIMESTAMP_TOLERANCE_MILLIS;
    }

    /**
     * Parses the timestamp header as decimal milliseconds.
     *
     * @return the parsed value, or null when the header is not a
     *         valid decimal millisecond timestamp.
     */
    private Long parseTimestamp(String timestamp) {

        if (timestamp.isBlank()) {
            return null;
        }

        /*
         * Only decimal digits are accepted. A leading sign, a decimal
         * point, whitespace or any other character makes the header
         * malformed.
         */
        for (int index = 0;
                index < timestamp.length();
                index++) {

            char character = timestamp.charAt(index);

            if (character < '0' || character > '9') {
                return null;
            }
        }

        try {
            return Long.valueOf(timestamp);

        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Decodes a lowercase hexadecimal signature.
     *
     * <p>AppSumo specifies the signature as 64 lowercase hexadecimal
     * characters. Uppercase hexadecimal is rejected, so only the
     * digits 0-9 and the letters a-f are accepted.
     *
     * @return the decoded bytes, or null when the signature is not
     *         valid lowercase hexadecimal.
     */
    private byte[] decodeHex(String signature) {

        byte[] decoded = new byte[signature.length() / 2];

        for (int index = 0;
                index < decoded.length;
                index++) {

            int high = hexDigit(signature.charAt(index * 2));
            int low = hexDigit(signature.charAt(index * 2 + 1));

            if (high < 0 || low < 0) {
                return null;
            }

            decoded[index] = (byte) ((high << 4) + low);
        }

        return decoded;
    }

    /**
     * Converts one lowercase hexadecimal character to its value.
     *
     * @return the value of the character, or -1 when it is not a
     *         lowercase hexadecimal digit.
     */
    private int hexDigit(char character) {

        if (character >= '0' && character <= '9') {
            return character - '0';
        }

        if (character >= 'a' && character <= 'f') {
            return character - 'a' + 10;
        }

        /*
         * Uppercase hexadecimal is deliberately not accepted.
         */
        return -1;
    }

    /**
     * Calculates the expected signature.
     *
     * <p>The timestamp is concatenated with the raw body with no
     * separator, exactly as AppSumo signs the request.
     */
    private byte[] sign(
            String privateKey,
            String timestamp,
            byte[] rawBody) {

        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);

            mac.init(new SecretKeySpec(
                    privateKey.getBytes(StandardCharsets.UTF_8),
                    HMAC_ALGORITHM
            ));

            mac.update(
                    timestamp.getBytes(StandardCharsets.UTF_8)
            );

            return mac.doFinal(rawBody);

        } catch (GeneralSecurityException exception) {
            throw new BusinessException(
                    "AppSumo webhook signature verification is unavailable."
            );
        }
    }
}
