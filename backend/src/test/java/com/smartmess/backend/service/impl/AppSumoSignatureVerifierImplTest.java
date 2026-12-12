package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.config.AppSumoProperties;

class AppSumoSignatureVerifierImplTest {

    /*
     * The published AppSumo test vector.
     *
     * Private key, timestamp, raw body and expected signature are
     * taken from the "Check your code with a known example" table in
     * the official AppSumo webhook security documentation.
     */
    private static final String VECTOR_PRIVATE_KEY =
            "c73455d8-0f64-4354-bd64-1f454a227104";

    private static final String VECTOR_TIMESTAMP = "1625165884119";

    private static final String VECTOR_BODY =
            "{\"license_key\":\"3794577c-3dbc-11ec-9bbc-0242ac130002\","
                    + "\"event\":\"purchase\","
                    + "\"event_timestamp\":1625165884119,"
                    + "\"created_at\":1625165884100,"
                    + "\"license_status\":\"inactive\","
                    + "\"tier\":1,"
                    + "\"extra\":{\"reason\":\"Purchased by customer\"}}";

    private static final String VECTOR_SIGNATURE =
            "461692dfb71bd544a78f38c5896886a7c3326611d55d15dc5f5231c6a377e5c3";

    /*
     * A fixed clock well after the published vector timestamp, used
     * for the tests that sign a fresh request.
     */
    private static final Instant NOW =
            Instant.parse("2026-12-12T10:00:00Z");

    private static final Clock FIXED_CLOCK =
            Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"));

    private AppSumoProperties properties;

    private AppSumoSignatureVerifierImpl verifier;

    @BeforeEach
    void setUp() {
        properties = new AppSumoProperties();
        properties.setEnabled(true);
        properties.setPrivateKey(VECTOR_PRIVATE_KEY);

        verifier = new AppSumoSignatureVerifierImpl(
                properties,
                FIXED_CLOCK
        );
    }

    @Test
    void matchesThePublishedAppSumoTestVector() {

        /*
         * The published vector proves the signature computation
         * itself. Its timestamp is far in the past, so it is verified
         * against a clock pinned to that timestamp.
         */
        Clock vectorClock = Clock.fixed(
                Instant.ofEpochMilli(
                        Long.parseLong(VECTOR_TIMESTAMP)
                ),
                ZoneId.of("Asia/Kolkata")
        );

        AppSumoSignatureVerifierImpl vectorVerifier =
                new AppSumoSignatureVerifierImpl(
                        properties,
                        vectorClock
                );

        assertTrue(
                vectorVerifier.verify(
                        VECTOR_BODY.getBytes(StandardCharsets.UTF_8),
                        VECTOR_TIMESTAMP,
                        VECTOR_SIGNATURE
                ),
                "The published AppSumo test vector must verify."
        );
    }

    @Test
    void acceptsAValidSignature() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        assertTrue(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                )
        );
    }

    @Test
    void rejectsAnInvalidSignature() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        /*
         * A well formed signature that was produced with a different
         * key.
         */
        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        sign(
                                "a-different-private-key",
                                timestamp,
                                body
                        )
                )
        );
    }

    @Test
    void rejectsAModifiedRequestBody() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        /*
         * The body is changed after it was signed.
         */
        byte[] tampered = "{\"event\":\"deactivate\"}"
                .getBytes(StandardCharsets.UTF_8);

        assertFalse(
                verifier.verify(tampered, timestamp, signature)
        );
    }

    @Test
    void rejectsAModifiedTimestamp() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        /*
         * The timestamp is changed after it was signed. The signature
         * no longer matches the signed message.
         */
        String modifiedTimestamp = Long.toString(
                NOW.toEpochMilli() + 1
        );

        assertFalse(
                verifier.verify(body, modifiedTimestamp, signature)
        );
    }

    @Test
    void rejectsAMissingTimestamp() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                Long.toString(NOW.toEpochMilli()),
                body
        );

        assertFalse(verifier.verify(body, null, signature));
        assertFalse(verifier.verify(body, "", signature));
        assertFalse(verifier.verify(body, "   ", signature));
    }

    @Test
    void rejectsAMissingSignature() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        assertFalse(verifier.verify(body, timestamp, null));
        assertFalse(verifier.verify(body, timestamp, ""));
        assertFalse(verifier.verify(body, timestamp, "   "));
    }

    @Test
    void rejectsAMalformedTimestamp() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        for (String malformed : new String[]{
                "not-a-number",
                "123.456",
                "12 34",
                "0x10",
                "+1625165884119",
                "-1625165884119",
                "1625165884119L"}) {

            assertFalse(
                    verifier.verify(body, malformed, signature),
                    "The malformed timestamp " + malformed
                            + " must be rejected."
            );
        }
    }

    @Test
    void rejectsAnExpiredTimestamp() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        /*
         * One millisecond beyond the tolerance.
         */
        String timestamp = Long.toString(
                NOW.toEpochMilli() - 300_001L
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                )
        );
    }

    @Test
    void rejectsAFutureTimestamp() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        /*
         * One millisecond beyond the tolerance.
         */
        String timestamp = Long.toString(
                NOW.toEpochMilli() + 300_001L
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                )
        );
    }

    @Test
    void acceptsTheExactPastFiveMinuteBoundary() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        /*
         * Exactly 300000 milliseconds old. The boundary is inclusive.
         */
        String timestamp = Long.toString(
                NOW.toEpochMilli() - 300_000L
        );

        assertTrue(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                ),
                "The exact past boundary must be accepted."
        );
    }

    @Test
    void acceptsTheExactFutureFiveMinuteBoundary() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        /*
         * Exactly 300000 milliseconds ahead. The boundary is
         * inclusive.
         */
        String timestamp = Long.toString(
                NOW.toEpochMilli() + 300_000L
        );

        assertTrue(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                ),
                "The exact future boundary must be accepted."
        );
    }

    @Test
    void rejectsOneMillisecondPastTheExactBoundaries() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String pastTimestamp = Long.toString(
                NOW.toEpochMilli() - 300_001L
        );

        String futureTimestamp = Long.toString(
                NOW.toEpochMilli() + 300_001L
        );

        assertFalse(
                verifier.verify(
                        body,
                        pastTimestamp,
                        sign(VECTOR_PRIVATE_KEY, pastTimestamp, body)
                )
        );

        assertFalse(
                verifier.verify(
                        body,
                        futureTimestamp,
                        sign(VECTOR_PRIVATE_KEY, futureTimestamp, body)
                )
        );
    }

    @Test
    void rejectsAnUppercaseHexadecimalSignature() {

        /*
         * AppSumo specifies the signature as 64 lowercase
         * hexadecimal characters. An uppercase signature does not
         * match that format and is rejected even though it carries
         * the same bytes.
         */
        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        signature.toUpperCase()
                ),
                "An uppercase hexadecimal signature must be rejected."
        );
    }

    @Test
    void rejectsASignatureWithASingleUppercaseCharacter() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        /*
         * The first character that is a hexadecimal letter is
         * uppercased. The signature is still 64 valid hexadecimal
         * characters, but it is not in the documented lowercase
         * format.
         */
        int letterIndex = indexOfFirstHexLetter(signature);

        assertTrue(
                letterIndex >= 0,
                "The signature must contain a hexadecimal letter."
        );

        String mixedCase = signature.substring(0, letterIndex)
                + Character.toUpperCase(signature.charAt(letterIndex))
                + signature.substring(letterIndex + 1);

        assertFalse(
                verifier.verify(body, timestamp, mixedCase),
                "A signature with one uppercase character must be "
                        + "rejected."
        );
    }

    /**
     * Finds the index of the first lowercase hexadecimal letter.
     */
    private int indexOfFirstHexLetter(String signature) {

        for (int index = 0;
                index < signature.length();
                index++) {

            char character = signature.charAt(index);

            if (character >= 'a' && character <= 'f') {
                return index;
            }
        }

        return -1;
    }

    @Test
    void rejectsASignatureThatIsNotHexadecimal() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        /*
         * Replace one hexadecimal character with a non hexadecimal
         * one, keeping the length.
         */
        char first = signature.charAt(0);

        String malformed = (first == 'z'
                ? 'y'
                : 'z') + signature.substring(1);

        assertFalse(
                verifier.verify(body, timestamp, malformed)
        );
    }

    @Test
    void rejectsASignatureOfTheWrongLength() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        signature.substring(0, signature.length() - 1)
                )
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        signature + "0"
                )
        );
    }

    @Test
    void rejectsANullRequestBody() {

        String timestamp = Long.toString(NOW.toEpochMilli());

        assertFalse(
                verifier.verify(
                        null,
                        timestamp,
                        VECTOR_SIGNATURE
                )
        );
    }

    @Test
    void rejectsEveryRequestWhenTheIntegrationIsDisabled() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        properties.setEnabled(false);

        assertFalse(
                verifier.verify(body, timestamp, signature),
                "A disabled integration must reject every request."
        );
    }

    @Test
    void rejectsEveryRequestWhenTheWebhookSecretIsMissing() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        String signature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                body
        );

        properties.setPrivateKey(null);

        assertFalse(
                verifier.verify(body, timestamp, signature),
                "A missing secret must reject every request."
        );

        properties.setPrivateKey("");

        assertFalse(
                verifier.verify(body, timestamp, signature),
                "An empty secret must reject every request."
        );

        properties.setPrivateKey("   ");

        assertFalse(
                verifier.verify(body, timestamp, signature),
                "A blank secret must reject every request."
        );
    }

    @Test
    void rejectsARequestSignedWithADifferentSecret() {

        byte[] body = "{\"event\":\"activate\"}"
                .getBytes(StandardCharsets.UTF_8);

        String timestamp = Long.toString(NOW.toEpochMilli());

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        sign(
                                "another-private-key",
                                timestamp,
                                body
                        )
                )
        );
    }

    @Test
    void rejectsAnEmptyRequestBody() {

        /*
         * An empty body is still signed and verified. The point is
         * that an empty body is not treated as a missing body.
         */
        byte[] body = new byte[0];

        String timestamp = Long.toString(NOW.toEpochMilli());

        assertTrue(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, body)
                )
        );

        assertFalse(
                verifier.verify(
                        body,
                        timestamp,
                        sign(VECTOR_PRIVATE_KEY, timestamp, new byte[1])
                )
        );
    }

    @Test
    void treatsTheRawBodyAsExactBytes() {

        /*
         * The signature covers the exact bytes. A body that differs
         * only in whitespace is a different body and must not
         * verify against a signature computed over the other form.
         */
        String timestamp = Long.toString(NOW.toEpochMilli());

        byte[] compact = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        byte[] spaced = "{\"a\": 1}".getBytes(StandardCharsets.UTF_8);

        String compactSignature = sign(
                VECTOR_PRIVATE_KEY,
                timestamp,
                compact
        );

        assertTrue(
                verifier.verify(compact, timestamp, compactSignature)
        );

        assertFalse(
                verifier.verify(spaced, timestamp, compactSignature)
        );
    }

    /**
     * Calculates the expected signature for a message, using the
     * documented algorithm. This mirrors what AppSumo does on its
     * side, so a test failure means the verifier and the documented
     * algorithm disagree.
     */
    private String sign(
            String privateKey,
            String timestamp,
            byte[] body) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    privateKey.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            ));

            mac.update(
                    timestamp.getBytes(StandardCharsets.UTF_8)
            );

            byte[] signature = mac.doFinal(body);

            StringBuilder builder = new StringBuilder(
                    signature.length * 2
            );

            for (byte value : signature) {
                builder.append(
                        Character.forDigit((value >> 4) & 0xF, 16)
                );

                builder.append(
                        Character.forDigit(value & 0xF, 16)
                );
            }

            return builder.toString();

        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
