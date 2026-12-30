package com.billavenue.bbps.service;

import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Field-level AES encryption for PAN/Aadhaar — byte-compatible with the legacy
 * service so existing {@code encrypted_aadhaar}/{@code encrypted_pan} values in
 * {@code bbpsdb.users} stay decryptable: {@code Cipher.getInstance("AES")}
 * (AES/ECB/PKCS5Padding), key = <b>first 16 chars</b> of
 * {@code encryption.secret-key}, Base64 output.
 */
@Service
public class FieldEncryptionService {

    private static final String ALGORITHM = "AES";

    private final String secretKey;

    /**
     * @param secretKey field-encryption key (env: ENCRYPTION_SECRET_KEY)
     */
    public FieldEncryptionService(@Value("${encryption.secret-key}") final String secretKey) {
        this.secretKey = secretKey;
    }

    /**
     * Encrypts a plaintext field.
     *
     * @param data plaintext (never null/empty in practice)
     * @return Base64 ciphertext
     * @throws RuntimeException on any crypto failure (legacy behavior)
     */
    public String encrypt(final String data) {
        try {
            SecretKeySpec key = new SecretKeySpec(secretKey.substring(0, 16).getBytes(), ALGORITHM);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(data.getBytes());
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new RuntimeException("Encryption failed", e);
        }
    }

    /**
     * Decrypts a Base64 ciphertext field.
     *
     * @param data Base64 ciphertext
     * @return plaintext
     * @throws RuntimeException on any crypto failure (legacy behavior)
     */
    public String decrypt(final String data) {
        try {
            SecretKeySpec key = new SecretKeySpec(secretKey.substring(0, 16).getBytes(), ALGORITHM);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key);
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(data));
            return new String(decrypted);
        } catch (Exception e) {
            throw new RuntimeException("Decryption failed", e);
        }
    }
}
