package com.billavenue.bbps.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Slice 0: {@code GET /api/v1/billavenue/health} byte-compat contract
 * (legacy BillerInfoController.health()) + actuator health used by the
 * watchdog.
 */
@SpringBootTest
@AutoConfigureMockMvc
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void health_returnsExactLegacyBody() throws Exception {
        mockMvc.perform(get("/api/v1/billavenue/health"))
                .andExpect(status().isOk())
                // strict JSON: exactly these four keys, no extras
                .andExpect(content().json(
                        "{\"success\":true,\"message\":\"Success\","
                                + "\"data\":\"BillAvenue Integration Service is running\","
                                + "\"error\":null}",
                        true));
    }

    @Test
    void actuatorHealth_returnsUp_forWatchdog() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void actuatorInfo_isExposed() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk());
    }
}
