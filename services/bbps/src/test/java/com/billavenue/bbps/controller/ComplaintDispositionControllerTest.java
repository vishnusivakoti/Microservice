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
 * Contract tests for the additive route
 * {@code GET /api/v1/billavenue/complaints/dispositions} (slice 5b).
 *
 * <p>Legacy has no such endpoint — there is no legacy byte target, so these
 * tests pin <b>our</b> envelope as the contract the frontend now depends on:
 * success envelope, message, the 8 codes in doc order (3016–3043), exact
 * first/last names, and field names {@code code}/{@code name}/
 * {@code parentDisposition}.</p>
 *
 * <p>Called without a token on purpose: the app is {@code permitAll} and the
 * frontend fetches this before the user does anything else.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class ComplaintDispositionControllerTest {

    private static final String URL = "/api/v1/billavenue/complaints/dispositions";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void dispositions_200_exactEnvelopePrefix() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Dispositions retrieved successfully"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void dispositions_bytePinEnvelopeHeadAndTail() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.startsWith(
                                "{\"success\":true,"
                                + "\"message\":\"Dispositions retrieved successfully\","
                                + "\"data\":[{\"code\":\"D11\","
                                + "\"name\":\"Transaction Successful, Amount Debited "
                                + "but services not received\","
                                + "\"parentDisposition\":\"Transaction Successful, Amount "
                                + "Debited but service not received by the customer or "
                                + "service disconnected or service stopped or LPSC levied "
                                + "by Biller.\"}"),
                        org.hamcrest.Matchers.endsWith(",\"error\":null}"))));
    }

    @Test
    void dispositions_8Rows_codesInDocOrder() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(8))
                .andExpect(jsonPath("$.data[0].code").value("D11"))
                .andExpect(jsonPath("$.data[1].code").value("D12"))
                .andExpect(jsonPath("$.data[2].code").value("D13"))
                .andExpect(jsonPath("$.data[3].code").value("D21"))
                .andExpect(jsonPath("$.data[4].code").value("D22"))
                .andExpect(jsonPath("$.data[5].code").value("D23"))
                .andExpect(jsonPath("$.data[6].code").value("D31"))
                .andExpect(jsonPath("$.data[7].code").value("D32"));
    }

    @Test
    void dispositions_exactWireNames_firstAndLast() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                // D11 — the value the frontend puts on the wire
                .andExpect(jsonPath("$.data[0].name").value(
                        "Transaction Successful, Amount Debited but services not received"))
                // D32
                .andExpect(jsonPath("$.data[7].name").value(
                        "Bill Paid but Amount not adjusted or still showing due amount"))
                // parent groups present (informational only, doc 3011–3012)
                .andExpect(jsonPath("$.data[0].parentDisposition").value(
                        "Transaction Successful, Amount Debited but service not received "
                        + "by the customer or service disconnected or service stopped "
                        + "or LPSC levied by Biller."))
                .andExpect(jsonPath("$.data[7].parentDisposition").value(
                        "Payment information not received or Delay in receiving payment "
                        + "information from the Biller."));
    }

    @Test
    void dispositions_fieldNames_code_name_parentDisposition() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                // exact key set the frontend maps onto its old {code,name} list
                .andExpect(jsonPath("$.data[0].code").exists())
                .andExpect(jsonPath("$.data[0].name").exists())
                .andExpect(jsonPath("$.data[0].parentDisposition").exists())
                .andExpect(jsonPath("$.data[0].dispositionName").doesNotExist())
                .andExpect(jsonPath("$.data[0].sortOrder").doesNotExist())
                .andExpect(jsonPath("$.data[0].id").doesNotExist());
    }
}
