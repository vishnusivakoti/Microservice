package com.billavenue.bbps.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.billavenue.bbps.dto.UpdateUserRequest;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.UserRepository;

/**
 * {@link UserService} unit tests — read/update flows, best-effort decrypt
 * (corrupt ciphertext → {@code ""}), not-found messages.
 */
class UserServiceTest {

    private UserRepository userRepository;
    private FieldEncryptionService encryptionService;
    private UserService userService;

    private static User storedUser() {
        User u = new User();
        u.setId(3L);
        u.setName("Read User");
        u.setEmail("read@example.com");
        u.setPhoneNumber("9123456780");
        u.setPassword("$2a$10$hashedpassword");
        u.setEncryptedAadhaar(null);   // set per-test
        u.setEncryptedPan(null);
        u.setRole("USER");
        u.setActive(true);
        return u;
    }

    private static UpdateUserRequest updateRequest(final String aadhaar, final String pan) {
        UpdateUserRequest r = new UpdateUserRequest();
        r.setAadhaar(aadhaar);
        r.setPan(pan);
        return r;
    }

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        encryptionService = new FieldEncryptionService("test-field-encryption-key");
        userService = new UserService(userRepository, encryptionService);
    }

    @Test
    void getUserById_decryptsPanAndAadhaar() {
        User u = storedUser();
        u.setEncryptedAadhaar(encryptionService.encrypt("123456789012"));
        u.setEncryptedPan(encryptionService.encrypt("ABCDE1234F"));
        when(userRepository.findById(3L)).thenReturn(Optional.of(u));

        User result = userService.getUserById(3L);

        assertThat(result.getEncryptedAadhaar()).isEqualTo("123456789012");
        assertThat(result.getEncryptedPan()).isEqualTo("ABCDE1234F");
        assertThat(result.getPassword()).isEqualTo("$2a$10$hashedpassword");
        assertThat(result.getId()).isEqualTo(3L);
    }

    @Test
    void getUserById_withCorruptCiphertext_setsEmptyStringNotThrow() {
        User u = storedUser();
        u.setEncryptedAadhaar("corrupt-not-base64!!");
        u.setEncryptedPan("corrupt-not-base64!!");
        when(userRepository.findById(3L)).thenReturn(Optional.of(u));

        User result = userService.getUserById(3L);

        assertThat(result.getEncryptedAadhaar()).isEmpty();
        assertThat(result.getEncryptedPan()).isEmpty();
    }

    @Test
    void getUserById_withNullEncryptedFields_returnsAsIs() {
        User u = storedUser();
        u.setEncryptedAadhaar(null);
        u.setEncryptedPan(null);
        when(userRepository.findById(3L)).thenReturn(Optional.of(u));

        User result = userService.getUserById(3L);

        assertThat(result.getEncryptedAadhaar()).isNull();
        assertThat(result.getEncryptedPan()).isNull();
    }

    @Test
    void getUserById_notFound_throwsExactLegacyMessage() {
        when(userRepository.findById(4242L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserById(4242L))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("User not found with ID: 4242");
    }

    @Test
    void updateUser_reEncryptsAndReturnsDecryptedView() {
        User u = storedUser();
        u.setEncryptedAadhaar(encryptionService.encrypt("old-aadhaar"));
        u.setEncryptedPan(encryptionService.encrypt("old-pan"));
        when(userRepository.findById(3L)).thenReturn(Optional.of(u));
        // Snapshot what the repository receives AT SAVE TIME (decryptInPlace
        // mutates the same instance afterwards — the legacy quirk analyzed in
        // DESIGN-LOCK §4.1: Hibernate's commit-flush therefore persists the
        // decrypted value, exactly like the legacy service).
        java.util.concurrent.atomic.AtomicReference<String> persistedAadhaar =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> persistedPan =
                new java.util.concurrent.atomic.AtomicReference<>();
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User arg = inv.getArgument(0);
            persistedAadhaar.set(arg.getEncryptedAadhaar());
            persistedPan.set(arg.getEncryptedPan());
            return arg;
        });

        User result = userService.updateUser(3L, updateRequest("999988887777", "ZXCVB9876K"));

        // ciphertext (not plaintext) handed to the repository at save() time
        assertThat(persistedAadhaar.get()).isNotEqualTo("999988887777");
        assertThat(encryptionService.decrypt(persistedAadhaar.get())).isEqualTo("999988887777");
        assertThat(persistedPan.get()).isNotEqualTo("ZXCVB9876K");
        assertThat(encryptionService.decrypt(persistedPan.get())).isEqualTo("ZXCVB9876K");

        // response view: decrypted in place (legacy behavior)
        assertThat(result.getEncryptedAadhaar()).isEqualTo("999988887777");
        assertThat(result.getEncryptedPan()).isEqualTo("ZXCVB9876K");
    }

    @Test
    void updateUser_notFound_throwsExactLegacyMessage() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateUser(99L, updateRequest("123456789012", "ABCDE1234F")))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("User not found with ID: 99");
    }
}
