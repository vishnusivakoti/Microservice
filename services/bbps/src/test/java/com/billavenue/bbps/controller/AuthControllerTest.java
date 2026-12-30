package com.billavenue.bbps.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * MockMvc contract tests for {@code /api/v1/auth/*} — envelope byte-compat
 * (all four keys incl. {@code error:null}), exact message strings, and the
 * approved 🔧 400-on-validation-deviation (legacy returned 500).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    private static String registerJson(final String name, final String email, final String phone,
                                       final String password, final String aadhaar, final String pan) throws Exception {
        var node = new ObjectMapper().createObjectNode();
        node.put("name", name);
        node.put("email", email);
        node.put("phoneNumber", phone);
        node.put("password", password);
        node.put("aadhaar", aadhaar);
        node.put("pan", pan);
        return new ObjectMapper().writeValueAsString(node);
    }

    private static User seedUser(final String email, final String phone, final String password, final boolean active) {
        User u = new User();
        u.setName("Seeded");
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setPassword(password);
        u.setEncryptedAadhaar("enc-aadhaar");
        u.setEncryptedPan("enc-pan");
        u.setRole("USER");
        u.setActive(active);
        return u;
    }

    @BeforeEach
    void cleanDb() {
        userRepository.deleteAll();
    }

    // --- register ---------------------------------------------------------

    @Test
    void register_valid_returns200EnvelopeWithToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("New User", "new@example.com", "9876543210",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("User registered successfully"))
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.userId").isNumber())
                .andExpect(jsonPath("$.data.name").value("New User"))
                .andExpect(jsonPath("$.data.email").value("new@example.com"));

        User stored = userRepository.findByEmail("new@example.com").orElseThrow();
        org.assertj.core.api.Assertions.assertThat(stored.getPassword()).startsWith("$2");
        org.assertj.core.api.Assertions.assertThat(stored.getActive()).isTrue();
    }

    @Test
    void register_duplicateEmail_returns400WithExactMessage() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Dup", "dup@example.com", "9876543210",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Dup2", "dup@example.com", "9111111111",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Email already registered"))
                .andExpect(jsonPath("$.error").value("Email already registered"));
    }

    @Test
    void register_duplicatePhone_returns400WithExactMessage() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("First", "first@example.com", "9876543210",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Second", "second@example.com", "9876543210",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Phone number already registered"));
    }

    @Test
    void register_invalidPhone_returns400_validationDeviation() throws Exception {
        // 🔧 legacy returned 500 here; approved deviation → 400
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Bad", "bad@example.com", "12345",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")))
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.containsString("Invalid phone number")));
    }

    @Test
    void register_missingFields_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")));
    }

    @Test
    void register_malformedJson_returns400_stableMessage() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed: malformed request body"));
    }

    // --- login ------------------------------------------------------------

    @Test
    void login_success_returns200WithExactMessage() throws Exception {
        userRepository.save(seedUser("li@example.com", "9876543211",
                passwordEncoder.encode("password123"), true));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"li@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Login successful"))
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.userId").isNumber())
                .andExpect(jsonPath("$.data.name").value("Seeded"))
                .andExpect(jsonPath("$.data.email").value("li@example.com"));
    }

    @Test
    void login_unknownEmail_returns400ExactMessage() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ghost@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
    }

    @Test
    void login_inactiveAccount_returns400ExactMessage() throws Exception {
        userRepository.save(seedUser("off@example.com", "9876543212",
                passwordEncoder.encode("password123"), false));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"off@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Account is inactive"));
    }

    @Test
    void login_wrongPassword_returns400ExactMessage() throws Exception {
        userRepository.save(seedUser("wp@example.com", "9876543213",
                passwordEncoder.encode("password123"), true));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"wp@example.com\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void login_blankEmail_returns400_validationDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")));
    }

    @Test
    void login_malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[1,2,3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed: malformed request body"));
    }

    @Test
    void register_thenLogin_roundTrip() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("RT", "rt@example.com", "9876543214",
                                "password123", "123456789012", "ABCDE1234F")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"rt@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Login successful"));

        Optional<User> stored = userRepository.findByEmail("rt@example.com");
        org.assertj.core.api.Assertions.assertThat(stored).isPresent();
    }
}
