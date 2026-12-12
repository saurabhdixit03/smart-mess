package com.smartmess.backend.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.exception.BusinessException;

class AppSumoLicenseKeyCipherTest {

    private static final String LICENSE_KEY =
            "3794577c-3dbc-11ec-9bbc-0242ac130002";

    private static final String ENCRYPTION_KEY = base64(
            "0123456789abcdef0123456789abcdef"
    );

    private static final String LOOKUP_HASH_KEY = base64(
            "fedcba9876543210fedcba9876543210"
    );

    private AppSumoProperties properties;

    private AppSumoLicenseKeyCipher cipher;

    @BeforeEach
    void setUp() {
        properties = new AppSumoProperties();
        properties.setEnabled(true);
        properties.setEncryptionKey(ENCRYPTION_KEY);
        properties.setLookupHashKey(LOOKUP_HASH_KEY);

        cipher = new AppSumoLicenseKeyCipher(properties);
    }

    @Test
    void encryptAndDecryptRoundTripReturnsOriginalKey() {

        byte[] ciphertext = cipher.encrypt(LICENSE_KEY);

        assertFalse(
                new String(
                        ciphertext,
                        StandardCharsets.ISO_8859_1
                ).contains(LICENSE_KEY),
                "The ciphertext must not contain the plaintext key."
        );

        assertEquals(
                LICENSE_KEY,
                cipher.decrypt(ciphertext)
        );
    }

    @Test
    void encryptUsesAFreshIvSoTheSameKeyEncryptsDifferently() {

        byte[] first = cipher.encrypt(LICENSE_KEY);
        byte[] second = cipher.encrypt(LICENSE_KEY);

        assertFalse(
                java.util.Arrays.equals(first, second),
                "Two encryptions of the same key must differ."
        );

        assertEquals(
                cipher.decrypt(first),
                cipher.decrypt(second)
        );
    }

    @Test
    void decryptRejectsTamperedCiphertext() {

        byte[] ciphertext = cipher.encrypt(LICENSE_KEY);

        /*
         * Flip one bit of the ciphertext body, past the IV.
         */
        ciphertext[ciphertext.length - 1] ^= 0x01;

        BusinessException exception =
                assertThrows(
                        BusinessException.class,
                        () -> cipher.decrypt(ciphertext)
                );

        assertEquals(
                "The stored license key could not be decrypted.",
                exception.getMessage()
        );
    }

    @Test
    void decryptRejectsATruncatedCiphertext() {

        byte[] ciphertext = cipher.encrypt(LICENSE_KEY);

        byte[] truncated = new byte[ciphertext.length - 8];

        System.arraycopy(
                ciphertext,
                0,
                truncated,
                0,
                truncated.length
        );

        assertThrows(
                BusinessException.class,
                () -> cipher.decrypt(truncated)
        );
    }

    @Test
    void decryptRejectsACiphertextEncryptedUnderAnotherKey() {

        AppSumoProperties otherProperties =
                new AppSumoProperties();

        otherProperties.setEnabled(true);
        otherProperties.setEncryptionKey(base64(
                "aaaabbbbccccddddaaaabbbbccccdddd"
        ));
        otherProperties.setLookupHashKey(LOOKUP_HASH_KEY);

        AppSumoLicenseKeyCipher otherCipher =
                new AppSumoLicenseKeyCipher(otherProperties);

        byte[] ciphertext = otherCipher.encrypt(LICENSE_KEY);

        assertThrows(
                BusinessException.class,
                () -> cipher.decrypt(ciphertext)
        );
    }

    @Test
    void lookupHashIsDeterministicForTheSameKey() {

        String first = cipher.lookupHash(LICENSE_KEY);
        String second = cipher.lookupHash(LICENSE_KEY);

        assertEquals(first, second);
        assertEquals(64, first.length());
        assertTrue(
                first.matches("[0-9a-f]{64}"),
                "The lookup hash must be lowercase hex."
        );
    }

    @Test
    void lookupHashDiffersForDifferentKeys() {

        assertNotEquals(
                cipher.lookupHash(LICENSE_KEY),
                cipher.lookupHash("2191a2c1-01a9-4060-8067-1b466484f21b")
        );
    }

    @Test
    void differentLookupHashSecretsProduceDifferentHashes() {

        AppSumoProperties otherProperties =
                new AppSumoProperties();

        otherProperties.setEnabled(true);
        otherProperties.setEncryptionKey(ENCRYPTION_KEY);
        otherProperties.setLookupHashKey(base64(
                "11112222333344441111222233334444"
        ));

        AppSumoLicenseKeyCipher otherCipher =
                new AppSumoLicenseKeyCipher(otherProperties);

        assertNotEquals(
                cipher.lookupHash(LICENSE_KEY),
                otherCipher.lookupHash(LICENSE_KEY)
        );
    }

    @Test
    void differentEncryptionSecretsProduceDifferentCiphertexts() {

        AppSumoProperties otherProperties =
                new AppSumoProperties();

        otherProperties.setEnabled(true);
        otherProperties.setEncryptionKey(base64(
                "aaaabbbbccccddddaaaabbbbccccdddd"
        ));
        otherProperties.setLookupHashKey(LOOKUP_HASH_KEY);

        AppSumoLicenseKeyCipher otherCipher =
                new AppSumoLicenseKeyCipher(otherProperties);

        assertFalse(
                java.util.Arrays.equals(
                        cipher.encrypt(LICENSE_KEY),
                        otherCipher.encrypt(LICENSE_KEY)
                )
        );
    }

    @Test
    void enabledIntegrationFailsSecurelyWhenEncryptionKeyIsMissing() {

        AppSumoProperties missing =
                new AppSumoProperties();

        missing.setEnabled(true);
        missing.setLookupHashKey(LOOKUP_HASH_KEY);

        assertThrows(
                BusinessException.class,
                () -> new AppSumoLicenseKeyCipher(missing)
        );
    }

    @Test
    void enabledIntegrationFailsSecurelyWhenLookupHashKeyIsMissing() {

        AppSumoProperties missing =
                new AppSumoProperties();

        missing.setEnabled(true);
        missing.setEncryptionKey(ENCRYPTION_KEY);

        assertThrows(
                BusinessException.class,
                () -> new AppSumoLicenseKeyCipher(missing)
        );
    }

    @Test
    void enabledIntegrationFailsSecurelyWhenEncryptionKeyHasWrongLength() {

        AppSumoProperties invalid =
                new AppSumoProperties();

        invalid.setEnabled(true);
        invalid.setEncryptionKey(base64("too-short"));
        invalid.setLookupHashKey(LOOKUP_HASH_KEY);

        assertThrows(
                BusinessException.class,
                () -> new AppSumoLicenseKeyCipher(invalid)
        );
    }

    @Test
    void enabledIntegrationFailsSecurelyWhenEncryptionKeyIsNotBase64() {

        AppSumoProperties invalid =
                new AppSumoProperties();

        invalid.setEnabled(true);
        invalid.setEncryptionKey("not base64 !!!");
        invalid.setLookupHashKey(LOOKUP_HASH_KEY);

        assertThrows(
                BusinessException.class,
                () -> new AppSumoLicenseKeyCipher(invalid)
        );
    }

    @Test
    void disabledIntegrationDoesNotRequireAnySecret() {

        AppSumoProperties disabled =
                new AppSumoProperties();

        disabled.setEnabled(false);

        AppSumoLicenseKeyCipher disabledCipher =
                new AppSumoLicenseKeyCipher(disabled);

        assertThrows(
                BusinessException.class,
                () -> disabledCipher.encrypt(LICENSE_KEY)
        );

        assertThrows(
                BusinessException.class,
                () -> disabledCipher.lookupHash(LICENSE_KEY)
        );
    }

    @Test
    void encryptRejectsABlankLicenseKey() {

        assertThrows(
                BusinessException.class,
                () -> cipher.encrypt("  ")
        );
    }

    @Test
    void decryptReturnsExactlyTheOriginalKeyForEveryCharacter() {

        String key = "a";

        byte[] ciphertext = cipher.encrypt(key);

        assertEquals(
                key,
                cipher.decrypt(ciphertext)
        );

        assertArrayEquals(
                key.getBytes(StandardCharsets.UTF_8),
                cipher.decrypt(ciphertext)
                        .getBytes(StandardCharsets.UTF_8)
        );
    }

    @Test
    void stateHashIsDeterministicAndLowercaseHex() {

        String state = "a-random-oauth-state-value";

        String first = cipher.stateHash(state);
        String second = cipher.stateHash(state);

        assertEquals(first, second);
        assertEquals(64, first.length());
        assertTrue(first.matches("[0-9a-f]{64}"));
        assertNotEquals(first, cipher.stateHash(state + "x"));
    }

    @Test
    void stateHashRejectsABlankState() {

        assertThrows(
                BusinessException.class,
                () -> cipher.stateHash(" ")
        );
    }

    private static String base64(String raw) {
        return Base64.getEncoder().encodeToString(
                raw.getBytes(StandardCharsets.UTF_8)
        );
    }
}
