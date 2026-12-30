package com.billavenue.bbps.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;

/**
 * Unit tests for {@link JwtService} — issue/verify parity with the legacy
 * service (HS256, raw secret bytes, userId claim, subject = email).
 */
class JwtServiceTest {

    private static final String SECRET = "test-secret-key-for-unit-tests-0123456789abcdef";
    private static final long ONE_DAY_MS = 86_400_000L;

    private final JwtService service = new JwtService(SECRET, ONE_DAY_MS);

    private static org.springframework.security.core.userdetails.UserDetails user(final String email) {
        return org.springframework.security.core.userdetails.User.withUsername(email)
                .password("irrelevant")
                .authorities("ROLE_USER")
                .build();
    }

    @Test
    void generateToken_containsSubjectAndUserIdClaim() {
        String token = service.generateToken("a@b.com", 7L);

        assertThat(service.extractUsername(token)).isEqualTo("a@b.com");
        assertThat(service.extractClaim(token, "userId")).isEqualTo(7);
    }

    @Test
    void isTokenValid_forMatchingUser_returnsTrue() {
        String token = service.generateToken("a@b.com", 7L);

        assertThat(service.isTokenValid(token, user("a@b.com"))).isTrue();
    }

    @Test
    void isTokenValid_forDifferentUser_returnsFalse() {
        String token = service.generateToken("a@b.com", 7L);

        assertThat(service.isTokenValid(token, user("other@b.com"))).isFalse();
    }

    @Test
    void isTokenValid_forExpiredToken_returnsFalse() {
        JwtService expiredService = new JwtService(SECRET, -1_000L);
        String token = expiredService.generateToken("a@b.com", 7L);

        assertThat(expiredService.isTokenValid(token, user("a@b.com"))).isFalse();
        assertThat(expiredService.extractUsername(token)).isNull();
    }

    @Test
    void extractUsername_forGarbageToken_returnsNullWithoutThrowing() {
        assertThat(service.extractUsername("not-a-jwt")).isNull();
        assertThat(service.extractClaim("not-a-jwt", "userId")).isNull();
    }

    @Test
    void isTokenValid_forExpiredTokenOnMainService_returnsFalse() {
        JwtService shortLived = new JwtService(SECRET, -1_000L);
        String token = shortLived.generateToken("a@b.com", 1L);

        assertThat(service.isTokenValid(token, user("a@b.com"))).isFalse();
    }

    @Test
    void generateToken_withDifferentSecret_doesNotValidate() {
        String token = service.generateToken("a@b.com", 7L);
        JwtService otherSecret = new JwtService("another-secret-key-abcdefghijklmnop", ONE_DAY_MS);

        assertThat(otherSecret.extractUsername(token)).isNull();
        assertThat(otherSecret.isTokenValid(token, user("a@b.com"))).isFalse();
    }
}
