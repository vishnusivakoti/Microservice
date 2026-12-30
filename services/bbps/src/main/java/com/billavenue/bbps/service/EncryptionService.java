package com.billavenue.bbps.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * BillAvenue envelope encryption — byte-compatible with the legacy
 * {@code com.OneIndiaPay.Service.EncryptionService}:
 *
 * <ul>
 *   <li>key = <b>MD5(workingKey UTF-8)</b> → 16 bytes → AES-128</li>
 *   <li>transformation {@code AES/CBC/PKCS5Padding} with the <b>fixed IV</b>
 *       {@code 00..0f} (the {@code iv} config value is intentionally ignored,
 *       as in legacy)</li>
 *   <li>output = <b>lowercase hex</b> (hand-rolled — identical bytes to
 *       commons-codec {@code Hex.encodeHexString}, no extra dependency)</li>
 * </ul>
 */
@Service
public class EncryptionService {

    private static final Logger log = LoggerFactory.getLogger(EncryptionService.class);

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/CBC/PKCS5Padding";

    /** Fixed IV as per BillAvenue specification (legacy hardcodes it too). */
    private static final byte[] FIXED_IV = {
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f
    };

    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

    /**
     * Encrypts plain text with AES-128 CBC (MD5-derived key, fixed IV).
     *
     * @param plainText text to encrypt
     * @param workingKey BillAvenue working key (MD5-hashed)
     * @param iv unused — kept for legacy signature parity (fixed IV is used)
     * @return lowercase hex ciphertext
     * @throws RuntimeException on any crypto failure (legacy behavior)
     */
    public String encrypt(final String plainText, final String workingKey, final String iv) {
        try {
            log.debug("Starting encryption... plain text length: {}", plainText.length());

            byte[] keyBytes = md5(workingKey);
            SecretKeySpec secretKey = new SecretKeySpec(keyBytes, ALGORITHM);
            IvParameterSpec ivSpec = new IvParameterSpec(FIXED_IV);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, ivSpec);

            byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            String encryptedHex = toHex(encryptedBytes);

            log.debug("Encryption successful. Encrypted length: {}", encryptedHex.length());
            return encryptedHex;

        } catch (Exception e) {
            log.error("Encryption failed", e);
            throw new RuntimeException("Encryption failed: " + e.getMessage(), e);
        }
    }

    /**
     * Decrypts lowercase/uppercase hex ciphertext with AES-128 CBC.
     *
     * @param encryptedText hex ciphertext
     * @param workingKey BillAvenue working key (MD5-hashed)
     * @param iv unused — kept for legacy signature parity
     * @return decrypted UTF-8 text
     * @throws RuntimeException on any crypto failure (legacy behavior)
     */
    public String decrypt(final String encryptedText, final String workingKey, final String iv) {
        try {
            log.debug("Starting decryption... encrypted text length: {}", encryptedText.length());

            byte[] keyBytes = md5(workingKey);
            byte[] encryptedBytes = fromHex(encryptedText);

            SecretKeySpec secretKey = new SecretKeySpec(keyBytes, ALGORITHM);
            IvParameterSpec ivSpec = new IvParameterSpec(FIXED_IV);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec);

            byte[] decryptedBytes = cipher.doFinal(encryptedBytes);
            String decryptedText = new String(decryptedBytes, StandardCharsets.UTF_8);

            log.debug("Decryption successful. Decrypted length: {}", decryptedText.length());
            return decryptedText;

        } catch (Exception e) {
            log.error("Decryption failed", e);
            throw new RuntimeException("Decryption failed: " + e.getMessage(), e);
        }
    }

    private static byte[] md5(final String workingKey) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        return md.digest(workingKey.getBytes(StandardCharsets.UTF_8));
    }

    private static String toHex(final byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX_CHARS[v >>> 4];
            out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(out);
    }

    private static byte[] fromHex(final String hex) {
        int len = hex.length();
        if (len % 2 != 0) {
            throw new IllegalArgumentException("Odd hex string length: " + len);
        }
        byte[] out = new byte[len / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("Invalid hex character at index " + (i * 2));
            }
            out[i] = (byte) ((hi << 4) + lo);
        }
        return out;
    }
}
