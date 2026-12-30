package com.billavenue.bbps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.FieldEncryptionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Cross-cutting byte-compat pins (DESIGN-LOCK §3) that only show up with the
 * full application context wired:
 *
 * <ol>
 *   <li>timestamps serialize as JSON <b>arrays</b> (raw mapper + JavaTimeModule)</li>
 *   <li>{@code password} present in the entity-leak response</li>
 *   <li>envelope always carries all four keys incl. {@code error:null}</li>
 *   <li>permitAll: anonymous requests are served (legacy parity)</li>
 *   <li>CORS wildcard headers</li>
 *   <li>Flyway V1 baseline present on the (test) database</li>
 * </ol>
 */
@SpringBootTest
@AutoConfigureMockMvc
class BbpsCompatibilityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FieldEncryptionService encryptionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long userId;

    @BeforeEach
    void seed() {
        userRepository.deleteAll();
        User u = new User();
        u.setName("Compat User");
        u.setEmail("compat@example.com");
        u.setPhoneNumber("9876543216");
        u.setPassword("$2a$10$legacyhash");
        u.setEncryptedAadhaar(encryptionService.encrypt("123456789012"));
        u.setEncryptedPan(encryptionService.encrypt("ABCDE1234F"));
        u.setRole("USER");
        u.setActive(true);
        userId = userRepository.save(u).getId();
    }

    @Test
    void jackson_serializesLocalDateTimeAsArray_pin1() throws Exception {
        User user = userRepository.findById(userId).orElseThrow();

        String json = objectMapper.writeValueAsString(user);
        JsonNode node = objectMapper.readTree(json);

        assertThat(node.get("createdAt").isArray()).isTrue();
        assertThat(node.get("createdAt").size()).isEqualTo(7);   // [y,m,d,h,m,s,nano]
        assertThat(node.get("createdAt").get(0).asInt()).isEqualTo(user.getCreatedAt().getYear());
        assertThat(node.get("updatedAt").isArray()).isTrue();
    }

    @Test
    void envelope_alwaysSerializesAllFourKeys_withNullError_pin3() throws Exception {
        JsonNode node = objectMapper.readTree(objectMapper.writeValueAsString(ApiResponse.success("ok")));

        assertThat(node.has("success")).isTrue();
        assertThat(node.has("message")).isTrue();
        assertThat(node.has("data")).isTrue();
        assertThat(node.has("error")).isTrue();
        assertThat(node.get("error").isNull()).isTrue();

        JsonNode err = objectMapper.readTree(objectMapper.writeValueAsString(ApiResponse.error("boom")));
        assertThat(err.get("success").asBoolean()).isFalse();
        assertThat(err.get("message").asText()).isEqualTo("boom");
        assertThat(err.get("error").asText()).isEqualTo("boom");
        assertThat(err.get("data").isNull()).isTrue();
    }

    @Test
    void getUser_anonymous_isServed_pin4_permitAll() throws Exception {
        // No Authorization header at all — legacy serves this (permitAll).
        mockMvc.perform(get("/api/v1/users/{id}", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.password").exists());   // entity-leak pin2
    }

    @Test
    void cors_preflight_returnsWildcardOrigin_pin5() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "https://ind1ape.com")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"));
    }

    @Test
    void flyway_baselineV1_present_pin6() {
        Integer historyRows = jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where installed_rank > 0", Integer.class);
        assertThat(historyRows).isGreaterThanOrEqualTo(1);

        // NOTE: Flyway 9.22 also stores a header row (installed_rank = -1,
        // version = NULL, "table created") — skip it.
        String version = jdbcTemplate.queryForObject(
                "select version from flyway_schema_history "
                        + "where installed_rank > 0 and success = true order by installed_rank limit 1",
                String.class);
        assertThat(version).isEqualTo("1");
    }

    @Test
    void usersTable_isUsable_withLegacyShape() {
        Integer columns = jdbcTemplate.queryForObject(
                "select count(*) from information_schema.columns where table_name = 'users'", Integer.class);
        assertThat(columns).isGreaterThanOrEqualTo(11);

        Integer rows = jdbcTemplate.queryForObject(
                "select count(*) from users where email = 'compat@example.com'", Integer.class);
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void unknownRequestBodyField_returns400_deviationFromLegacy500() throws Exception {
        // 🔧 legacy raw mapper rejected unknown props → catch-all 500;
        // same rejection now maps to 400 (approved deviation).
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"x\",\"surprise\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Validation failed")));
    }
}
