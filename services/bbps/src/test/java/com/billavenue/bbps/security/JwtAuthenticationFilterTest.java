package com.billavenue.bbps.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.FieldEncryptionService;
import com.billavenue.bbps.service.JwtService;

/**
 * {@link JwtAuthenticationFilter} behavior — legacy byte-compat pin
 * (DESIGN-LOCK §3.4): the filter <b>never rejects</b>; it only populates the
 * SecurityContext when a valid Bearer token maps to an existing user.
 */
class JwtAuthenticationFilterTest {

    private static final String SECRET = "test-secret-key-for-unit-tests-0123456789abcdef";

    private JwtService jwtService;
    private UserRepository userRepository;
    private JwtAuthenticationFilter filter;

    private static User dbUser() {
        User u = new User();
        u.setId(9L);
        u.setName("Filter User");
        u.setEmail("filter@example.com");
        u.setPhoneNumber("9000000001");
        u.setPassword("x");
        u.setEncryptedAadhaar("a");
        u.setEncryptedPan("p");
        u.setRole("USER");
        u.setActive(true);
        return u;
    }

    private void runFilter(final String authHeader) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users/1");
        if (authHeader != null) {
            request.addHeader("Authorization", authHeader);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
    }

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, 86_400_000L);
        userRepository = mock(UserRepository.class);
        CustomUserDetailsService userDetailsService = new CustomUserDetailsService(userRepository);
        filter = new JwtAuthenticationFilter(jwtService, userDetailsService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void noAuthorizationHeader_leavesContextEmpty_andContinues() throws Exception {
        runFilter(null);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void malformedToken_leavesContextEmpty_withoutThrowing() throws Exception {
        runFilter("Bearer garbage-token");

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void nonBearerScheme_leavesContextEmpty() throws Exception {
        runFilter("Basic dXNlcjpwYXNz");

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void validToken_populatesContextWithEmailAsName() throws Exception {
        when(userRepository.findByEmail("filter@example.com")).thenReturn(Optional.of(dbUser()));
        String token = jwtService.generateToken("filter@example.com", 9L);

        runFilter("Bearer " + token);

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getName()).isEqualTo("filter@example.com");
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
    }

    @Test
    void validTokenForUnknownUser_leavesContextEmpty() throws Exception {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        String token = jwtService.generateToken("ghost@example.com", 99L);

        runFilter("Bearer " + token);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void expiredToken_leavesContextEmpty() throws Exception {
        JwtService expired = new JwtService(SECRET, -1_000L);
        String token = expired.generateToken("filter@example.com", 9L);

        runFilter("Bearer " + token);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void validTokenButUserDetailsServiceFails_leavesContextEmpty() throws Exception {
        // findByEmail throws -> filter must swallow, not propagate
        when(userRepository.findByEmail("filter@example.com")).thenThrow(new IllegalStateException("db down"));
        String token = jwtService.generateToken("filter@example.com", 9L);

        runFilter("Bearer " + token);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void userDetailsAuthorities_deriveFromRole() {
        when(userRepository.findByEmail("filter@example.com")).thenReturn(Optional.of(dbUser()));

        UserDetails details = new CustomUserDetailsService(userRepository)
                .loadUserByUsername("filter@example.com");

        assertThat(details.getUsername()).isEqualTo("filter@example.com");
        assertThat(details.getAuthorities()).extracting("authority")
                .containsExactly("ROLE_USER");
    }

    @Test
    void userDetails_unknownEmail_throwsUsernameNotFound() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new CustomUserDetailsService(userRepository).loadUserByUsername("ghost@example.com"))
                .isInstanceOf(org.springframework.security.core.userdetails.UsernameNotFoundException.class)
                .hasMessageContaining("ghost@example.com");
    }

    @Test
    void fieldEncryption_isWiredForUserFields() {
        FieldEncryptionService svc = new FieldEncryptionService("test-field-encryption-key");
        assertThat(svc.decrypt(svc.encrypt("123456789012"))).isEqualTo("123456789012");
    }
}
