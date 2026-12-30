package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.dto.BillValidationRequest;
import com.billavenue.bbps.dto.BillValidationResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.exception.BillValidationNotSupportedException;
import com.billavenue.bbps.service.BillValidationService;

/**
 * MockMvc contract tests for {@code POST /api/v1/billavenue/bill-validation}
 * — the <b>200-on-error</b> legacy contract (BEHAVIOR-MAP row 19: failures
 * answer HTTP 200 with {@code ApiResponse.error("Bill validation failed",
 * err)} where message and error differ), success envelope/message pins, body
 * → DTO mapping (incl. nested inputParams), and the approved 400 deviation
 * for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillValidationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BillValidationService billValidationService;

    private BillValidationResponse successResponse() {
        final BillValidationResponse response = new BillValidationResponse();
        response.setApprovalRefNo("AB123456");
        response.setResponseCode("000");
        response.setResponseReason("Successful");
        response.setComplianceCode("");
        response.setComplianceReason("");
        return response;
    }

    private String body() {
        return "{\"agentId\":\"CC01CC01513515340681\",\"billerId\":\"OTNS00005XXZ43\","
                + "\"inputParams\":{\"input\":["
                + "{\"paramName\":\"CustomerId\",\"paramValue\":\"h696077\"}]}}";
    }

    @Test
    void post_200_exactEnvelope() throws Exception {
        when(billValidationService.validateBill(any())).thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/bill-validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Bill validation completed successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.approvalRefNo").value("AB123456"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void post_failure_isStillHTTP200_errorEnvelope() throws Exception {
        when(billValidationService.validateBill(any()))
                .thenThrow(new BillAvenueException(
                        "Failed to validate bill: Empty response received"));

        mockMvc.perform(post("/api/v1/billavenue/bill-validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                // legacy quirk: HTTP 200, NOT 4xx (BEHAVIOR-MAP row 19)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Bill validation failed"))
                .andExpect(jsonPath("$.error",
                        containsString("Failed to validate bill")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void post_bodyMappedToService_includingNestedInputs() throws Exception {
        when(billValidationService.validateBill(any())).thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/bill-validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isOk());

        final ArgumentCaptor<BillValidationRequest> captor =
                ArgumentCaptor.forClass(BillValidationRequest.class);
        verify(billValidationService).validateBill(captor.capture());
        final BillValidationRequest request = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals(
                "CC01CC01513515340681", request.getAgentId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "OTNS00005XXZ43", request.getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(1,
                request.getInputParams().getInput().size());
        org.junit.jupiter.api.Assertions.assertEquals("CustomerId",
                request.getInputParams().getInput().get(0).getParamName());
        org.junit.jupiter.api.Assertions.assertEquals("h696077",
                request.getInputParams().getInput().get(0).getParamValue());
    }

    @Test
    void post_neverCalled_whenMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/bill-validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
        verify(billValidationService, never()).validateBill(any());
    }

    @Test
    void post_notSupportedGate_isHTTP400_notTheLegacy200Quirk() throws Exception {
        // Fix 3 (user decision 2026-12-27): the custom exception is rethrown
        // past the controller's 200-on-error catch → global handler → 400
        // with message == error (standard contract).
        when(billValidationService.validateBill(any()))
                .thenThrow(new BillValidationNotSupportedException(
                        "Bill validation is not supported for biller: OTNS00005XXZ43"));

        mockMvc.perform(post("/api/v1/billavenue/bill-validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Bill validation is not supported for biller: OTNS00005XXZ43"))
                .andExpect(jsonPath("$.error")
                        .value("Bill validation is not supported for biller: OTNS00005XXZ43"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
