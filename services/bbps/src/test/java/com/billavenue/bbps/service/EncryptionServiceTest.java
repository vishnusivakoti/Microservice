package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Known-answer tests for the BillAvenue envelope cipher. The expected hex
 * strings were produced by an <b>independent</b> implementation (Python
 * {@code cryptography}, AES-128-CBC, key = MD5(workingKey), IV 00..0f) on
 * 2026-12-26 — so these tests pin the exact wire bytes BillAvenue will see,
 * not just self-consistency.
 */
class EncryptionServiceTest {

    private final EncryptionService service = new EncryptionService();

    private static final String REQUEST_XML =
            "<billerInfoRequest><billerId>OTME00005XXZ43</billerId></billerInfoRequest>";

    // --- Known-answer vectors (independent Python implementation) -----------

    @Test
    void encrypt_mdmRequestXml_matchesIndependentVector() {
        String expected = "fc8ba99a96e3d95fdb7016c8e1a8ceaef6809c6184f8b18d10887bd8cd9941fd"
                + "008fbb68c4049d25cb430615b951d311eba10be649e358764da33ed5d50c87be"
                + "04fc60bc5f44277ba8ccb89b6bbfb1d8";
        assertEquals(expected, service.encrypt(REQUEST_XML, "testworkingkey", "any-iv-ignored"));
    }

    @Test
    void encrypt_shortPlaintext_matchesIndependentVector() {
        assertEquals("d4dfabebf3a2357e67d88bc6ac4f65e2", service.encrypt("ping", "k", null));
        assertEquals("7e558b105e1856154e04c95af9ef7cd4",
                service.encrypt("<x/>", "testworkingkey", null));
    }

    @Test
    void decrypt_knownVector_roundTripsToOriginal() {
        String cipherHex = "fc8ba99a96e3d95fdb7016c8e1a8ceaef6809c6184f8b18d10887bd8cd9941fd"
                + "008fbb68c4049d25cb430615b951d311eba10be649e358764da33ed5d50c87be"
                + "04fc60bc5f44277ba8ccb89b6bbfb1d8";
        assertEquals(REQUEST_XML, service.decrypt(cipherHex, "testworkingkey", null));
    }

    @Test
    void decrypt_uppercaseHex_accepted() {
        String upper = "D4DFABEBF3A2357E67D88BC6AC4F65E2";
        assertEquals("ping", service.decrypt(upper, "k", null));
    }

    // --- Legacy quirks ------------------------------------------------------

    @Test
    void encrypt_ivParameterIsIgnored_fixedIvUsed() {
        // Legacy hardcodes IV 00..0f — the configured iv must NOT change output.
        String withIvA = service.encrypt("payload", "key123", "0123456789abcdef");
        String withIvB = service.encrypt("payload", "key123", "completely-different-iv");
        assertEquals(withIvA, withIvB);
    }

    @Test
    void encryptDecrypt_longRoundTrip_preservesBytes() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            sb.append("<param>value-").append(i).append("</param>");
        }
        String plain = sb.toString();
        String hex = service.encrypt(plain, "working-key", null);
        assertTrue(hex.matches("[0-9a-f]+"), "lowercase hex expected");
        assertEquals(plain, service.decrypt(hex, "working-key", null));
        assertNotEquals(plain, hex);
    }

    // --- Failure behavior (legacy: RuntimeException with exact prefix) ------

    @Test
    void decrypt_wrongKey_throwsLegacyMessage() {
        String hex = service.encrypt("secret", "right-key", null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.decrypt(hex, "wrong-key", null));
        assertTrue(ex.getMessage().startsWith("Decryption failed"),
                "legacy message prefix expected, got: " + ex.getMessage());
    }

    @Test
    void decrypt_oddLengthHex_throwsLegacyMessage() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.decrypt("abc", "key", null));
        assertTrue(ex.getMessage().startsWith("Decryption failed"));
    }

    @Test
    void encrypt_nullPlaintext_throwsLegacyMessage() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.encrypt(null, "key", null));
        assertTrue(ex.getMessage().startsWith("Encryption failed"));
    }
}
