package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillFetchRequest;
import com.billavenue.bbps.dto.BillFetchResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.BillFetchService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * MockMvc contract tests for the two {@code /api/v1/billavenue} bill-fetch
 * routes — envelope/message byte-compat pins ({@code "Bill fetched
 * successfully"} / {@code "Test successful - Bill fetched"}), the approved 400
 * deviations for malformed bodies, upstream error passthrough, and the
 * config-driven test-route literals (F2/F3 — legacy hardcoded them in source).
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillFetchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BillAvenueConfig config;

    @MockBean
    private BillFetchService billFetchService;

    private BillFetchResponse errorResponse() {
        BillFetchResponse response = new BillFetchResponse();
        response.setResponseCode("001");
        response.setRequestId("LARHN90CAI1KGOGIHHSFP4HA8WW63601829");
        BillFetchResponse.ErrorInfo errorInfo = new BillFetchResponse.ErrorInfo();
        BillFetchResponse.Error error = new BillFetchResponse.Error();
        error.setErrorCode("BFR001");
        error.setErrorMessage("Incorrect / invalid Customer account");
        errorInfo.setError(java.util.List.of(error));
        response.setErrorInfo(errorInfo);
        return response;
    }

    // --- POST /bill-fetch ------------------------------------------------------

    @Test
    void postBillFetch_200_exactEnvelope() throws Exception {
        when(billFetchService.fetchBill(any())).thenReturn(errorResponse());

        mockMvc.perform(post("/api/v1/billavenue/bill-fetch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\","
                                + "\"customerInfo\":{\"customerMobile\":\"9892506507\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Bill fetched successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.responseCode").value("001"))
                .andExpect(jsonPath("$.data.requestId")
                        .value("LARHN90CAI1KGOGIHHSFP4HA8WW63601829"))
                .andExpect(jsonPath("$.data.errorInfo.error[0].errorCode").value("BFR001"))
                .andExpect(jsonPath("$.data.errorInfo.error[0].errorMessage")
                        .value("Incorrect / invalid Customer account"));

        verify(billFetchService).fetchBill(any());
    }

    @Test
    void postBillFetch_malformedJson_400ApprovedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/bill-fetch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Validation failed")));

        verify(billFetchService, never()).fetchBill(any());
    }

    @Test
    void postBillFetch_emptyBody_400ApprovedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/bill-fetch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Validation failed")));

        verify(billFetchService, never()).fetchBill(any());
    }

    @Test
    void postBillFetch_upstreamError_400ExactLegacyMessage() throws Exception {
        when(billFetchService.fetchBill(any()))
                .thenThrow(new BillAvenueException("Empty response received"));

        mockMvc.perform(post("/api/v1/billavenue/bill-fetch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Empty response received"))
                .andExpect(jsonPath("$.error").value("Empty response received"));
    }

    @Test
    void postBillFetch_noAuth_still200_permitAllParity() throws Exception {
        when(billFetchService.fetchBill(any())).thenReturn(errorResponse());

        // No Authorization header — legacy protects nothing (permitAll).
        mockMvc.perform(post("/api/v1/billavenue/bill-fetch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\"}"))
                .andExpect(status().isOk());
    }

    // --- GET /test/bill-fetch/{billerId}/{customerId} ---------------------------

    @Test
    void testBillFetch_200_exactLegacyTestMessage() throws Exception {
        when(billFetchService.fetchBill(any())).thenReturn(errorResponse());

        mockMvc.perform(get("/api/v1/billavenue/test/bill-fetch/{billerId}/{customerId}",
                        "DELECTRICITY01", "12345"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Test successful - Bill fetched"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.responseCode").value("001"));
    }

    @Test
    void testBillFetch_buildsRequestFromConfig_notFromSourceLiterals() throws Exception {
        when(billFetchService.fetchBill(any())).thenReturn(errorResponse());

        mockMvc.perform(get("/api/v1/billavenue/test/bill-fetch/{billerId}/{customerId}",
                        "DELECTRICITY01", "ACCT-99"))
                .andExpect(status().isOk());

        ArgumentCaptor<BillFetchRequest> captor = ArgumentCaptor.forClass(BillFetchRequest.class);
        verify(billFetchService).fetchBill(captor.capture());
        BillFetchRequest request = captor.getValue();

        // F2/F3: every literal legacy hardcoded now comes from config.
        org.junit.jupiter.api.Assertions.assertEquals(config.getAgentId(),
                request.getAgentId(), "agentId from config");
        org.junit.jupiter.api.Assertions.assertEquals("DELECTRICITY01",
                request.getBillerId(), "billerId path variable");
        org.junit.jupiter.api.Assertions.assertEquals("AGT",
                request.getAgentDeviceInfo().getInitChannel());
        org.junit.jupiter.api.Assertions.assertEquals(config.getDefaultDeviceIp(),
                request.getAgentDeviceInfo().getIp(), "device ip from config");
        org.junit.jupiter.api.Assertions.assertEquals(config.getDefaultDeviceMac(),
                request.getAgentDeviceInfo().getMac(), "device mac from config");
        org.junit.jupiter.api.Assertions.assertEquals(config.getTestFetchMobile(),
                request.getCustomerInfo().getCustomerMobile(), "mobile from config");
        org.junit.jupiter.api.Assertions.assertEquals(config.getTestFetchEmail(),
                request.getCustomerInfo().getCustomerEmail(), "email from config");
        org.junit.jupiter.api.Assertions.assertEquals(config.getTestFetchAdhaar(),
                request.getCustomerInfo().getCustomerAdhaar(), "aadhaar from config");
        org.junit.jupiter.api.Assertions.assertEquals(config.getTestFetchPan(),
                request.getCustomerInfo().getCustomerPan(), "pan from config");
        org.junit.jupiter.api.Assertions.assertEquals(1,
                request.getInputParams().getInput().size());
        org.junit.jupiter.api.Assertions.assertEquals("CustomerId",
                request.getInputParams().getInput().get(0).getParamName());
        org.junit.jupiter.api.Assertions.assertEquals("ACCT-99",
                request.getInputParams().getInput().get(0).getParamValue(),
                "customerId path variable flows into the input param");
    }

    @Test
    void testBillFetch_unknownBillerId_forwardedToService_noPathValidation()
            throws Exception {
        when(billFetchService.fetchBill(any())).thenReturn(errorResponse());

        // Legacy has NO path constraints here — short ids reach the CU, which
        // answers E011 "Biller Id Invalid" (verified live 2026-12-27).
        mockMvc.perform(get("/api/v1/billavenue/test/bill-fetch/{billerId}/{customerId}",
                        "SHORT", "1"))
                .andExpect(status().isOk());

        ArgumentCaptor<BillFetchRequest> captor = ArgumentCaptor.forClass(BillFetchRequest.class);
        verify(billFetchService).fetchBill(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals("SHORT",
                captor.getValue().getBillerId());
    }

    @Test
    void testBillFetch_fieldOrder_responseCodeFirst() throws Exception {
        BillFetchResponse ok = new BillFetchResponse();
        ok.setResponseCode("000");
        ok.setRequestId("ZD1EBU7S0GKCULPFPT5Q4MSWM5T63601842");
        when(billFetchService.fetchBill(any())).thenReturn(ok);

        String body = mockMvc.perform(get(
                        "/api/v1/billavenue/test/bill-fetch/{billerId}/{customerId}",
                        "DELECTRICITY01", "12345"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode data = new ObjectMapper().readTree(body).path("data");
        org.junit.jupiter.api.Assertions.assertTrue(
                body.contains("\"data\":{\"responseCode\":\"000\",\"requestId\":\""),
                "data key order must be responseCode first — got: "
                        + data.toString());
    }
}
