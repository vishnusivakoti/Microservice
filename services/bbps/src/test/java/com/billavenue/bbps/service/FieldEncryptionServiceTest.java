package com.billavenue.bbps.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link FieldEncryptionService} — round-trip and legacy
 * byte-compat properties (AES/ECB via {@code Cipher.getInstance("AES")},
 * 16-char key slice, Base64 output).
 */
class FieldEncryptionServiceTest {

    private final FieldEncryptionService service = new FieldEncryptionService("test-field-encryption-key");

    @Test
    void encrypt_thenDecrypt_roundTrips() {
        String cipher = service.encrypt("123456789012");

        assertThat(service.decrypt(cipher)).isEqualTo("123456789012");
    }

    @Test
    void encrypt_isDeterministic_likeLegacyEcb() {
        // Legacy used ECB (no IV): same plaintext must produce same ciphertext —
        // this is what keeps old rows in bbpsdb decryptable after the rewrite.
        assertThat(service.encrypt("PAN1234567")).isEqualTo(service.encrypt("PAN1234567"));
    }

    @Test
    void encrypt_panAndAadhaar_roundTrip() {
        String pan = "ABCDE1234F";
        String aadhaar = "999988887777";

        assertThat(service.decrypt(service.encrypt(pan))).isEqualTo(pan);
        assertThat(service.decrypt(service.encrypt(aadhaar))).isEqualTo(aadhaar);
    }

    @Test
    void decrypt_forGarbageInput_throwsRuntimeException() {
        assertThatThrownBy(() -> service.decrypt("!!!not-base64!!!"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Decryption failed");
    }

    @Test
    void encrypt_forNull_throwsRuntimeException() {
        assertThatThrownBy(() -> service.encrypt(null))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Encryption failed");
    }

    @Test
    void decrypt_withWrongKeySlice_throwsRuntimeException() {
        String cipher = service.encrypt("123456789012");
        FieldEncryptionService wrongKey = new FieldEncryptionService("totally-different-key-xyz");

        assertThatThrownBy(() -> wrongKey.decrypt(cipher))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Decryption failed");
    }
}
