package com.smartmess.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.exception.BusinessException;

/**
 * Encrypts AppSumo license keys at rest and computes the deterministic
 * lookup hash used to find a licence by its key.
 *
 * <p>Two independent secrets are used:
 *
 * <ul>
 *   <li>An AES-256-GCM key encrypts the complete license key so it
 *       stays recoverable for support lookups. GCM is authenticated, so
 *       a tampered ciphertext fails to decrypt.</li>
 *   <li>A separate HMAC-SHA256 key computes the lookup hash. Using a
 *       keyed HMAC rather than a plain SHA-256 digest prevents an
 *       attacker with a database dump from confirming candidate keys
 *       by hashing them, and keeps the lookup hash independent of the
 *       encryption key.</li>
 * </ul>
 *
 * <p>The configuration is validated when the bean is created. When the
 * licensing integration is enabled, a missing or malformed secret
 * fails the application start rather than silently falling back to an
 * insecure default.
 */
@Service
public class AppSumoLicenseKeyCipher {

    private static final String CIPHER_TRANSFORMATION =
            "AES/GCM/NoPadding";

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private static final int AES_KEY_LENGTH_BYTES = 32;

    private static final int GCM_TAG_LENGTH_BITS = 128;

    private static final int GCM_IV_LENGTH_BYTES = 12;

    private static final int LOOKUP_HASH_LENGTH_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    private final byte[] encryptionKey;

    private final byte[] lookupHashKey;

    public AppSumoLicenseKeyCipher(
            AppSumoProperties properties) {

        if (!properties.isEnabled()) {
            /*
             * The integration is disabled. The secrets are not
             * required, and the component must not be able to encrypt
             * with a placeholder key.
             */
            this.encryptionKey = null;
            this.lookupHashKey = null;
            return;
        }

        this.encryptionKey = decodeEncryptionKey(
                properties.getEncryptionKey()
        );

        this.lookupHashKey = decodeLookupHashKey(
                properties.getLookupHashKey()
        );
    }

    /**
     * Encrypts a complete license key.
     *
     * <p>A fresh random IV is generated for every call and is stored
     * as the prefix of the returned ciphertext, so encrypting the same
     * key twice produces different results.
     */
    public byte[] encrypt(String licenseKey) {

        requireConfigured();

        if (licenseKey == null || licenseKey.isBlank()) {
            throw new BusinessException(
                    "A license key is required for encryption."
            );
        }

        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];

            secureRandom.nextBytes(iv);

            Cipher cipher =
                    Cipher.getInstance(CIPHER_TRANSFORMATION);

            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(
                            encryptionKey,
                            "AES"
                    ),
                    new GCMParameterSpec(
                            GCM_TAG_LENGTH_BITS,
                            iv
                    )
            );

            byte[] ciphertext = cipher.doFinal(
                    licenseKey.getBytes(StandardCharsets.UTF_8)
            );

            byte[] result =
                    new byte[iv.length + ciphertext.length];

            System.arraycopy(
                    iv,
                    0,
                    result,
                    0,
                    iv.length
            );

            System.arraycopy(
                    ciphertext,
                    0,
                    result,
                    iv.length,
                    ciphertext.length
            );

            return result;

        } catch (GeneralSecurityException exception) {
            throw new BusinessException(
                    "The license key could not be encrypted."
            );
        }
    }

    /**
     * Decrypts a previously encrypted license key.
     *
     * <p>A tampered or truncated ciphertext is rejected by the GCM
     * authentication tag and never returns a partial value.
     */
    public String decrypt(byte[] ciphertext) {

        requireConfigured();

        if (ciphertext == null
                || ciphertext.length
                        <= GCM_IV_LENGTH_BYTES) {

            throw new BusinessException(
                    "The stored license key is not readable."
            );
        }

        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];

            System.arraycopy(
                    ciphertext,
                    0,
                    iv,
                    0,
                    GCM_IV_LENGTH_BYTES
            );

            Cipher cipher =
                    Cipher.getInstance(CIPHER_TRANSFORMATION);

            cipher.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(
                            encryptionKey,
                            "AES"
                    ),
                    new GCMParameterSpec(
                            GCM_TAG_LENGTH_BITS,
                            iv
                    )
            );

            byte[] plaintext = cipher.doFinal(
                    ciphertext,
                    GCM_IV_LENGTH_BYTES,
                    ciphertext.length - GCM_IV_LENGTH_BYTES
            );

            return new String(
                    plaintext,
                    StandardCharsets.UTF_8
            );

        } catch (GeneralSecurityException exception) {
            /*
             * The GCM authentication tag did not match. The
             * ciphertext was tampered with or was encrypted under a
             * different key.
             */
            throw new BusinessException(
                    "The stored license key could not be decrypted."
            );
        }
    }

    /**
     * Computes the deterministic keyed lookup hash of a license key.
     *
     * <p>The same key always produces the same hash, so the hash can
     * be used for an exact match lookup. A different secret produces a
     * different hash.
     */
    public String lookupHash(String licenseKey) {

        requireConfigured();

        if (licenseKey == null || licenseKey.isBlank()) {
            throw new BusinessException(
                    "A license key is required for lookup hashing."
            );
        }

        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);

            mac.init(new SecretKeySpec(
                    lookupHashKey,
                    HMAC_ALGORITHM
            ));

            byte[] hash = mac.doFinal(
                    licenseKey.getBytes(StandardCharsets.UTF_8)
            );

            return toHex(hash);

        } catch (GeneralSecurityException exception) {
            throw new BusinessException(
                    "The license key lookup hash could not be computed."
            );
        }
    }

    /**
     * Computes the SHA-256 hash of an OAuth state value.
     *
     * <p>The state value is a high entropy random value, so a plain
     * digest is sufficient here. The lookup hash is used instead for
     * license keys, which are lower entropy.
     */
    public String stateHash(String state) {

        if (state == null || state.isBlank()) {
            throw new BusinessException(
                    "An OAuth state value is required."
            );
        }

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return toHex(digest.digest(
                    state.getBytes(StandardCharsets.UTF_8)
            ));

        } catch (GeneralSecurityException exception) {
            throw new BusinessException(
                    "The OAuth state hash could not be computed."
            );
        }
    }

    private void requireConfigured() {

        if (encryptionKey == null || lookupHashKey == null) {
            throw new BusinessException(
                    "AppSumo licensing encryption is not configured."
            );
        }
    }

    private byte[] decodeEncryptionKey(String configuredKey) {

        if (configuredKey == null || configuredKey.isBlank()) {
            throw new BusinessException(
                    "AppSumo licensing encryption key is not configured."
            );
        }

        byte[] decoded;

        try {
            decoded = Base64.getDecoder().decode(configuredKey);

        } catch (IllegalArgumentException exception) {
            throw new BusinessException(
                    "AppSumo licensing encryption key is not valid base64."
            );
        }

        if (decoded.length != AES_KEY_LENGTH_BYTES) {
            throw new BusinessException(
                    "AppSumo licensing encryption key must decode to "
                            + AES_KEY_LENGTH_BYTES + " bytes."
            );
        }

        return decoded;
    }

    private byte[] decodeLookupHashKey(String configuredKey) {

        if (configuredKey == null || configuredKey.isBlank()) {
            throw new BusinessException(
                    "AppSumo licensing lookup hash key is not configured."
            );
        }

        byte[] decoded;

        try {
            decoded = Base64.getDecoder().decode(configuredKey);

        } catch (IllegalArgumentException exception) {
            throw new BusinessException(
                    "AppSumo licensing lookup hash key is not valid base64."
            );
        }

        if (decoded.length < LOOKUP_HASH_LENGTH_BYTES) {
            throw new BusinessException(
                    "AppSumo licensing lookup hash key must decode to at "
                            + "least " + LOOKUP_HASH_LENGTH_BYTES
                            + " bytes."
            );
        }

        return decoded;
    }

    private String toHex(byte[] bytes) {

        StringBuilder builder = new StringBuilder(
                bytes.length * 2
        );

        for (byte value : bytes) {
            builder.append(
                    Character.forDigit(
                            (value >> 4) & 0xF,
                            16
                    )
            );

            builder.append(
                    Character.forDigit(value & 0xF, 16)
            );
        }

        return builder.toString();
    }
}
