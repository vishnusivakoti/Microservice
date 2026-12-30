package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.dto.DepositEnquiryRequest;
import com.billavenue.bbps.dto.DepositEnquiryResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.DepositEnquiryService;

/**
 * MockMvc contract tests for the new {@code POST
 * /api/v1/billavenue/deposit-enquiry} route — the standard <b>400</b>
 * contract (user decision 2026-12-27: no try/catch → global handler,
 * message == error — deliberately NOT the 200-on-error quirk), envelope and
 * message pins, JSON body → DTO mapping (incl. the bare {@code agents}
 * array), and the approved 400 deviation for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DepositEnquiryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DepositEnquiryService depositEnquiryService;

    private DepositEnquiryResponse successResponse() {
        final DepositEnquiryResponse response = new DepositEnquiryResponse();
        response.setResponseCode("000");
        response.setInstituteId("CC01");
        response.setCurrentBalance("1000.00");
        response.setCurrency("INR");
        response.setTransaction(List.of());
        return response;
    }

    private String body() {
        return "{\"fromDate\":\"2024-04-01\",\"toDate\":\"2024-04-01\","
                + "\"transType\":\"\",\"agents\":[],"
                + "\"transactionId\":\"\",\"requestId\":\"\"}";
    }

    @Test
    void post_200_exactEnvelope() throws Exception {
        when(depositEnquiryService.fetchDepositDetails(any()))
                .thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/deposit-enquiry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Deposit details retrieved successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.instituteId").value("CC01"))
                .andExpect(jsonPath("$.data.currentBalance").value("1000.00"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void post_failure_isHTTP400_not200() throws Exception {
        when(depositEnquiryService.fetchDepositDetails(any()))
                .thenThrow(new BillAvenueException(
                        "Failed to fetch deposit details: Empty response received"));

        mockMvc.perform(post("/api/v1/billavenue/deposit-enquiry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                // user decision: standard 400 contract (NOT 200-on-error)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message",
                        containsString("Failed to fetch deposit details")))
                // one-arg factory: message == error
                .andExpect(jsonPath("$.error",
                        containsString("Failed to fetch deposit details")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void post_bodyMappedToService_includingAgentsArray() throws Exception {
        when(depositEnquiryService.fetchDepositDetails(any()))
                .thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/deposit-enquiry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromDate\":\"2017-07-10\",\"toDate\":\"2017-07-15\","
                                + "\"transType\":\"DR\","
                                + "\"agents\":[\"OU21AB11AGT000008032\","
                                + "\"OU21AB11AGT000008034\"]}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<DepositEnquiryRequest> captor =
                ArgumentCaptor.forClass(DepositEnquiryRequest.class);
        verify(depositEnquiryService).fetchDepositDetails(captor.capture());
        final DepositEnquiryRequest request = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("2017-07-10", request.getFromDate());
        org.junit.jupiter.api.Assertions.assertEquals("2017-07-15", request.getToDate());
        org.junit.jupiter.api.Assertions.assertEquals("DR", request.getTransType());
        org.junit.jupiter.api.Assertions.assertEquals(List.of(
                "OU21AB11AGT000008032", "OU21AB11AGT000008034"), request.getAgents());
    }

    @Test
    void post_neverCalled_whenMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/deposit-enquiry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
        verify(depositEnquiryService, never()).fetchDepositDetails(any());
    }
}
