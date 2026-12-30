package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.BillPaymentResponse;
import com.billavenue.bbps.dto.GeneratePaymentRequest;
import com.billavenue.bbps.dto.TransactionDTO;
import com.billavenue.bbps.entity.BillPayment;
import com.billavenue.bbps.entity.BillPaymentInputParam;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.BillPaymentService;

/**
 * MockMvc contract tests for the three {@code /api/v2/billavenue} routes —
 * envelope/message byte-compat pins ({@code "Payment processed
 * successfully"} / {@code "Payment request generated successfully"}), the
 * legacy {@code /transactions} status quirks (401 / 404 / 200), the approved
 * 400 deviations for malformed bodies, and the redacted catch-all 500 for the
 * legacy NPE on a body without {@code billFetchResponse}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class NewBillPaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NewBillPaymentController controller;

    @MockBean
    private BillPaymentService billPaymentService;

    @MockBean
    private BillPaymentRepository billPaymentRepository;

    @MockBean
    private UserRepository userRepository;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private BillPaymentResponse errorResponse() {
        final BillPaymentResponse response = new BillPaymentResponse();
        response.setResponseCode("001");
        response.setRequestId("FIXTURE000000000000000000000001");
        final BillPaymentResponse.ErrorInfo errorInfo = new BillPaymentResponse.ErrorInfo();
        final BillPaymentResponse.Error error = new BillPaymentResponse.Error();
        error.setErrorCode("E031");
        error.setErrorMessage("Mobile number invalid");
        errorInfo.setError(List.of(error));
        response.setErrorInfo(errorInfo);
        return response;
    }

    // --- POST /bill-payment ------------------------------------------------------

    @Test
    void postBillPayment_200_exactEnvelope() throws Exception {
        when(billPaymentService.makePayment(any())).thenReturn(errorResponse());

        mockMvc.perform(post("/api/v2/billavenue/bill-payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\","
                                + "\"amountInfo\":{\"amount\":900}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Payment processed successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.responseCode").value("001"))
                .andExpect(jsonPath("$.data.requestId")
                        .value("FIXTURE000000000000000000000001"))
                .andExpect(jsonPath("$.data.errorInfo.error[0].errorCode").value("E031"))
                .andExpect(jsonPath("$.data.errorInfo.error[0].errorMessage")
                        .value("Mobile number invalid"));

        verify(billPaymentService).makePayment(any());
    }

    @Test
    void postBillPayment_malformedJson_400ApprovedDeviation() throws Exception {
        mockMvc.perform(post("/api/v2/billavenue/bill-payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Validation failed")));

        verify(billPaymentService, never()).makePayment(any());
    }

    @Test
    void postBillPayment_upstreamError_400ExactLegacyMessage() throws Exception {
        when(billPaymentService.makePayment(any()))
                .thenThrow(new BillAvenueException("Empty response received"));

        mockMvc.perform(post("/api/v2/billavenue/bill-payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Empty response received"))
                .andExpect(jsonPath("$.error").value("Empty response received"));
    }

    @Test
    void postBillPayment_noAuth_still200_permitAllParity() throws Exception {
        when(billPaymentService.makePayment(any())).thenReturn(errorResponse());

        // No Authorization header — legacy protects nothing (permitAll).
        mockMvc.perform(post("/api/v2/billavenue/bill-payment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\"}"))
                .andExpect(status().isOk());
    }

    // --- POST /generate-payment-request ------------------------------------------

    @Test
    void postGeneratePaymentRequest_200_exactEnvelope() throws Exception {
        final BillPaymentRequest paymentRequest = new BillPaymentRequest();
        paymentRequest.setBillerId("DELECTRICITY01");
        paymentRequest.setPaymentRefId("FIXTURE000000000000000000000001");
        when(billPaymentService.generatePaymentRequest(any())).thenReturn(paymentRequest);

        mockMvc.perform(post("/api/v2/billavenue/generate-payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMode\":\"Cash\",\"billFetchResponse\":{}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Payment request generated successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.billerId").value("DELECTRICITY01"))
                .andExpect(jsonPath("$.data.paymentRefId")
                        .value("FIXTURE000000000000000000000001"));

        verify(billPaymentService).generatePaymentRequest(any());
    }

    @Test
    void postGeneratePaymentRequest_missingBillFetchResponse_500RedactedNpeParity()
            throws Exception {
        // Legacy dereferences billFetchResponse in the log line → NPE → 500.
        // Our catch-all redacts the message (approved 🔧 deviation) but keeps
        // the 500 status and never calls the service.
        mockMvc.perform(post("/api/v2/billavenue/generate-payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMode\":\"Cash\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));

        verify(billPaymentService, never()).generatePaymentRequest(any());
    }

    @Test
    void postGeneratePaymentRequest_malformedJson_400ApprovedDeviation() throws Exception {
        mockMvc.perform(post("/api/v2/billavenue/generate-payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[1,2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Validation failed")));

        verify(billPaymentService, never()).generatePaymentRequest(any());
    }

    // --- GET /transactions --------------------------------------------------------

    @Test
    void getTransactions_noAuth_404UnknownUser_byteCompatQuirk() throws Exception {
        // Anonymous auth counts as authenticated → falls through to the user
        // lookup → 404 (verified live against legacy 2026-12-27).
        when(userRepository.findByEmail("anonymousUser")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v2/billavenue/transactions"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("User not found"))
                .andExpect(jsonPath("$.data").value((String) null))
                .andExpect(jsonPath("$.error").value("User not found"));
    }

    @Test
    void getTransactions_nullAuthentication_401explicitQuirk() {
        // The explicit 401 branch (legacy line 57-59): only reachable when the
        // SecurityContext holds no authentication at all.
        SecurityContextHolder.clearContext();

        final ResponseEntity<ApiResponse<List<TransactionDTO>>> response =
                controller.getUserTransactions();

        assertEquals(401, response.getStatusCode().value());
        assertEquals("User not authenticated", response.getBody().getMessage());
        verify(billPaymentRepository, never()).findByUserId(any());
    }

    @Test
    void getTransactions_authenticated_mapsDtoList_withConsumerNumberFallback() {
        final User user = new User();
        user.setId(42L);
        user.setEmail("retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com")).thenReturn(Optional.of(user));

        final BillPayment withParams = new BillPayment();
        withParams.setId(1L);
        withParams.setCreatedAt(LocalDateTime.of(2026, 12, 27, 10, 30));
        withParams.setBillerName("Electricity_Dummy");
        final BillPaymentInputParam param = new BillPaymentInputParam();
        param.setParamName("CustomerId");
        param.setParamValue("12345");
        withParams.setInputParams(List.of(param));
        withParams.setTxnRefId("CC013194BAAE00044817");
        withParams.setRequestId("REQ1");
        withParams.setRespAmount("90000");
        withParams.setPaymentMode("Cash");
        withParams.setResponseCode("000");
        withParams.setResponseReason("Successful");

        final BillPayment withoutParams = new BillPayment();
        withoutParams.setId(2L);
        withoutParams.setCreatedAt(LocalDateTime.of(2026, 12, 26, 9, 0));
        withoutParams.setBillerName("Water_Dummy");
        withoutParams.setInputParams(null);
        withoutParams.setTxnRefId("CC013194BAAE00044818");
        withoutParams.setRequestId("REQ2");
        withoutParams.setRespAmount("4500");
        withoutParams.setPaymentMode("UPI");
        withoutParams.setResponseCode("001");
        withoutParams.setResponseReason("Failure");

        when(billPaymentRepository.findByUserId(42L))
                .thenReturn(List.of(withParams, withoutParams));

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("retailer@test.com", "n/a", "USER"));

        final ResponseEntity<ApiResponse<List<TransactionDTO>>> response =
                controller.getUserTransactions();

        assertEquals(200, response.getStatusCode().value());
        assertEquals("Transactions fetched successfully", response.getBody().getMessage());
        final List<TransactionDTO> transactions = response.getBody().getData();
        assertEquals(2, transactions.size());

        final TransactionDTO first = transactions.get(0);
        assertEquals(1L, first.getId());
        assertEquals("Electricity_Dummy", first.getBillerName());
        assertEquals("12345", first.getConsumerNumber(),
                "consumer number = first input param value");
        assertEquals("CC013194BAAE00044817", first.getTxnRefId());
        assertEquals("REQ1", first.getRequestId());
        assertEquals("90000", first.getRespAmount());
        assertEquals("Cash", first.getPaymentMode());
        assertEquals("000", first.getResponseCode());
        assertEquals("Successful", first.getResponseReason());

        assertEquals("N/A", transactions.get(1).getConsumerNumber(),
                "no input params → legacy fallback 'N/A'");
    }

    @Test
    void getTransactions_responseKeyOrder_matchesLegacyDtoDeclaration() {
        final User user = new User();
        user.setId(42L);
        user.setEmail("retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com")).thenReturn(Optional.of(user));

        final BillPayment payment = new BillPayment();
        payment.setId(1L);
        payment.setCreatedAt(LocalDateTime.of(2026, 12, 27, 10, 30));
        payment.setBillerName("Electricity_Dummy");
        payment.setInputParams(List.of());
        when(billPaymentRepository.findByUserId(42L)).thenReturn(List.of(payment));

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("retailer@test.com", "n/a", "USER"));

        final ResponseEntity<ApiResponse<List<TransactionDTO>>> response =
                controller.getUserTransactions();

        final String json = serialize(response.getBody().getData());
        org.junit.jupiter.api.Assertions.assertTrue(
                json.startsWith("[{\"id\":1,\"createdAt\":["),
                "array timestamps + declaration order (id, createdAt, …) — got: "
                        + json.substring(0, Math.min(80, json.length())));
    }

    private String serialize(final Object value) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                    .writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void makePayment_neverCalledForGenerateRoute_andViceVersa() throws Exception {
        // Route isolation: each endpoint talks to its own service method.
        when(billPaymentService.generatePaymentRequest(any()))
                .thenReturn(new BillPaymentRequest());

        mockMvc.perform(post("/api/v2/billavenue/generate-payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMode\":\"Cash\",\"billFetchResponse\":{}}"))
                .andExpect(status().isOk());

        verify(billPaymentService, never()).makePayment(any());
        final ArgumentCaptor<GeneratePaymentRequest> captor =
                ArgumentCaptor.forClass(GeneratePaymentRequest.class);
        verify(billPaymentService).generatePaymentRequest(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals("Cash",
                captor.getValue().getPaymentMode());
    }
}
