package com.billavenue.bbps.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.FieldEncryptionService;

/**
 * MockMvc contract tests for {@code /api/v1/users/{userId}} — entity-leak
 * byte-compat pins (password present, decrypted PAN/Aadhaar, array-form
 * timestamps) and exact message strings.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FieldEncryptionService encryptionService;

    private Long userId;

    @BeforeEach
    void seed() {
        userRepository.deleteAll();
        User u = new User();
        u.setName("Profile User");
        u.setEmail("profile@example.com");
        u.setPhoneNumber("9876543215");
        u.setPassword("$2a$10$legacyhash");
        u.setEncryptedAadhaar(encryptionService.encrypt("123456789012"));
        u.setEncryptedPan(encryptionService.encrypt("ABCDE1234F"));
        u.setRole("USER");
        u.setActive(true);
        userId = userRepository.save(u).getId();
    }

    // --- GET --------------------------------------------------------------

    @Test
    void getUser_returns200EnvelopeWithExactMessageAndDecryptedFields() throws Exception {
        mockMvc.perform(get("/api/v1/users/{id}", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("User fetched successfully"))
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(jsonPath("$.data.id").value(userId.intValue()))
                .andExpect(jsonPath("$.data.name").value("Profile User"))
                .andExpect(jsonPath("$.data.email").value("profile@example.com"))
                .andExpect(jsonPath("$.data.phoneNumber").value("9876543215"))
                .andExpect(jsonPath("$.data.role").value("USER"))
                .andExpect(jsonPath("$.data.active").value(true))
                // byte-compat pins: entity leak + decrypted PII + array timestamps
                .andExpect(jsonPath("$.data.password").value("$2a$10$legacyhash"))
                .andExpect(jsonPath("$.data.encryptedAadhaar").value("123456789012"))
                .andExpect(jsonPath("$.data.encryptedPan").value("ABCDE1234F"))
                .andExpect(jsonPath("$.data.createdAt").isArray())
                .andExpect(jsonPath("$.data.updatedAt").exists());
    }

    @Test
    void getUser_unknownId_returns400ExactMessage() throws Exception {
        mockMvc.perform(get("/api/v1/users/{id}", 999999))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("User not found with ID: 999999"))
                .andExpect(jsonPath("$.error").value("User not found with ID: 999999"));
    }

    @Test
    void getUser_nonNumericId_returns500GenericMessage_legacyParity() throws Exception {
        // legacy: catch-all → 500 (with leak); new: 500 (message redacted 🔧)
        mockMvc.perform(get("/api/v1/users/{id}", "abc"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.error").value("An unexpected error occurred"));
    }

    // --- PUT --------------------------------------------------------------

    @Test
    void updateUser_returns200WithDecryptedNewValues() throws Exception {
        mockMvc.perform(put("/api/v1/users/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaar\":\"999988887777\",\"pan\":\"ZXCVB9876K\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("User updated successfully"))
                .andExpect(jsonPath("$.data.encryptedAadhaar").value("999988887777"))
                .andExpect(jsonPath("$.data.encryptedPan").value("ZXCVB9876K"));

        User reloaded = userRepository.findById(userId).orElseThrow();
        // LEGACY QUIRK (byte-compat, DESIGN-LOCK §4.1): updateUser decrypts the
        // managed entity AFTER save(), so Hibernate's commit-flush persists the
        // PLAINTEXT — the legacy service does exactly this (verified: live rows
        // are ciphertext only because no one has ever called PUT on legacy).
        org.assertj.core.api.Assertions
                .assertThat(reloaded.getEncryptedAadhaar()).isEqualTo("999988887777");
        org.assertj.core.api.Assertions
                .assertThat(reloaded.getEncryptedPan()).isEqualTo("ZXCVB9876K");
    }

    @Test
    void updateUser_unknownId_returns400ExactMessage() throws Exception {
        mockMvc.perform(put("/api/v1/users/{id}", 888888)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaar\":\"999988887777\",\"pan\":\"ZXCVB9876K\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("User not found with ID: 888888"));
    }

    @Test
    void updateUser_invalidPan_returns400_validationDeviation() throws Exception {
        // 🔧 legacy returned 500 here; approved deviation → 400
        mockMvc.perform(put("/api/v1/users/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaar\":\"999988887777\",\"pan\":\"not-a-pan\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")))
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.containsString("Invalid PAN format")));
    }

    @Test
    void updateUser_missingFields_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/users/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")));
    }

    @Test
    void updateUser_malformedJson_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/users/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{{{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed: malformed request body"));
    }

    @Test
    void getUser_afterUpdate_returnsEmptyFields_legacyQuirk() throws Exception {
        // LEGACY QUIRK (byte-compat): the row now holds plaintext; the
        // best-effort decrypt fails (invalid Base64/padding) and both the
        // legacy and the new service return "" for these fields.
        mockMvc.perform(put("/api/v1/users/{id}", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaar\":\"111122223333\",\"pan\":\"AAAAA0000B\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/{id}", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.encryptedAadhaar").value(""))
                .andExpect(jsonPath("$.data.encryptedPan").value(""));
    }
}
