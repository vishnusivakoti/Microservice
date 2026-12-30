package com.billavenue.bbps.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.billavenue.bbps.dto.LoginRequest;
import com.billavenue.bbps.dto.LoginResponse;
import com.billavenue.bbps.dto.RegisterRequest;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.UserRepository;

/**
 * {@link AuthService} unit tests — every branch: register (happy, dup email,
 * dup phone) and login (happy, unknown, inactive, wrong password), plus JWT
 * issuance parity (token subject = email, userId claim).
 */
class AuthServiceTest {

    private static final String TEST_KEY = "test-field-encryption-key";

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private FieldEncryptionService encryptionService;
    private JwtService jwtService;
    private AuthService authService;

    private static RegisterRequest registerRequest() {
        RegisterRequest r = new RegisterRequest();
        r.setName("Test User");
        r.setEmail("user@example.com");
        r.setPhoneNumber("9876543210");
        r.setPassword("password123");
        r.setAadhaar("123456789012");
        r.setPan("ABCDE1234F");
        return r;
    }

    private static LoginRequest loginRequest(final String email, final String password) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword(password);
        return r;
    }

    private static User existingUser(final String email, final String rawPassword, final boolean active) {
        User u = new User();
        u.setId(5L);
        u.setName("Existing");
        u.setEmail(email);
        u.setPhoneNumber("9876543210");
        u.setPassword(new BCryptPasswordEncoder().encode(rawPassword));
        u.setEncryptedAadhaar("enc-aadhaar");
        u.setEncryptedPan("enc-pan");
        u.setRole("USER");
        u.setActive(active);
        return u;
    }

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder();
        encryptionService = new FieldEncryptionService(TEST_KEY);
        jwtService = new JwtService("test-secret-key-for-unit-tests-0123456789abcdef", 86_400_000L);
        authService = new AuthService(userRepository, passwordEncoder, encryptionService, jwtService);
    }

    @Test
    void register_createsUserWithBcryptAndEncryptedFields_andReturnsToken() {
        when(userRepository.existsByEmail(any())).thenReturn(false);
        when(userRepository.existsByPhoneNumber(any())).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(11L);
            return u;
        });

        LoginResponse resp = authService.register(registerRequest());

        assertThat(resp.getUserId()).isEqualTo(11L);
        assertThat(resp.getName()).isEqualTo("Test User");
        assertThat(resp.getEmail()).isEqualTo("user@example.com");
        assertThat(resp.getToken()).isNotBlank();
        assertThat(jwtService.extractUsername(resp.getToken())).isEqualTo("user@example.com");
        assertThat(((Number) jwtService.extractClaim(resp.getToken(), "userId")).longValue())
                .isEqualTo(11L);

        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getPassword()).startsWith("$2");                       // bcrypt, not plaintext
        assertThat(saved.getPassword()).isNotEqualTo("password123");
        assertThat(encryptionService.decrypt(saved.getEncryptedAadhaar())).isEqualTo("123456789012");
        assertThat(encryptionService.decrypt(saved.getEncryptedPan())).isEqualTo("ABCDE1234F");
        assertThat(saved.getActive()).isTrue();
        assertThat(saved.getRole()).isEqualTo("USER");
    }

    @Test
    void register_duplicateEmail_throws400Message_andDoesNotSave() {
        when(userRepository.existsByEmail("user@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest()))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("Email already registered");

        verify(userRepository, never()).save(any());
    }

    @Test
    void register_duplicatePhone_throws400Message_andDoesNotSave() {
        when(userRepository.existsByEmail(any())).thenReturn(false);
        when(userRepository.existsByPhoneNumber("9876543210")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest()))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("Phone number already registered");

        verify(userRepository, never()).save(any());
    }

    @Test
    void login_success_returnsTokenWithClaims() {
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(existingUser("user@example.com", "password123", true)));

        LoginResponse resp = authService.login(loginRequest("user@example.com", "password123"));

        assertThat(resp.getUserId()).isEqualTo(5L);
        assertThat(resp.getName()).isEqualTo("Existing");
        assertThat(resp.getEmail()).isEqualTo("user@example.com");
        assertThat(jwtService.extractUsername(resp.getToken())).isEqualTo("user@example.com");
        assertThat(((Number) jwtService.extractClaim(resp.getToken(), "userId")).longValue())
                .isEqualTo(5L);
    }

    @Test
    void login_unknownEmail_throwsExactLegacyMessage() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("ghost@example.com", "password123")))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_inactiveAccount_throwsExactLegacyMessage() {
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(existingUser("user@example.com", "password123", false)));

        assertThatThrownBy(() -> authService.login(loginRequest("user@example.com", "password123")))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("Account is inactive");
    }

    @Test
    void login_wrongPassword_throwsExactLegacyMessage() {
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(existingUser("user@example.com", "password123", true)));

        assertThatThrownBy(() -> authService.login(loginRequest("user@example.com", "wrong-password")))
                .isInstanceOf(BillAvenueException.class)
                .hasMessage("Invalid email or password");
    }
}
