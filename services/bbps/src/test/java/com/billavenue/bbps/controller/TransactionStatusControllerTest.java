package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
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

import com.billavenue.bbps.dto.TransactionStatusRequest;
import com.billavenue.bbps.dto.TransactionStatusResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.TransactionStatusService;

/**
 * MockMvc contract tests for the two {@code /api/v1/billavenue/
 * transaction-status} routes — envelope/message byte-compat pins
 * ({@code "Transaction status retrieved successfully"}), body → DTO mapping,
 * the GET path-variable → request mapping (dates stay null, legacy lines
 * 38–40), the 400 {@link BillAvenueException} envelope, and the approved 400
 * deviation for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TransactionStatusControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransactionStatusController controller;

    @MockBean
    private TransactionStatusService transactionStatusService;

    private TransactionStatusResponse successResponse() {
        final TransactionStatusResponse response = new TransactionStatusResponse();
        response.setResponseCode("000");
        response.setResponseReason("SUCCESS");
        final TransactionStatusResponse.TxnInfo txn = new TransactionStatusResponse.TxnInfo();
        txn.setAgentId("CC01CC01513515340681");
        txn.setAmount("100000");
        txn.setBillerId("OTME00005XXZ43");
        txn.setTxnReferenceId("CC013194BAAE00044817");
        txn.setTxnStatus("SUCCESS");
        txn.setMobile("9898990084");
        response.setTxnList(java.util.List.of(txn));
        return response;
    }

    // --- POST /transaction-status ----------------------------------------------

    @Test
    void postTransactionStatus_200_exactEnvelope() throws Exception {
        when(transactionStatusService.getTransactionStatus(any()))
                .thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/transaction-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trackType\":\"TRANS_REF_ID\","
                                + "\"trackValue\":\"CC013194BAAE00044817\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Transaction status retrieved successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.responseReason").value("SUCCESS"))
                .andExpect(jsonPath("$.data.txnList[0].txnReferenceId")
                        .value("CC013194BAAE00044817"))
                .andExpect(jsonPath("$.data.errorInfo").doesNotExist())
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void postTransactionStatus_bodyMappedToService() throws Exception {
        when(transactionStatusService.getTransactionStatus(any()))
                .thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/transaction-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trackType\":\"MOBILE_NO\","
                                + "\"trackValue\":\"9876543210\","
                                + "\"fromDate\":\"2016-09-02\","
                                + "\"toDate\":\"2016-09-06\"}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<TransactionStatusRequest> captor =
                ArgumentCaptor.forClass(TransactionStatusRequest.class);
        verify(transactionStatusService).getTransactionStatus(captor.capture());
        final TransactionStatusRequest request = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("MOBILE_NO", request.getTrackType());
        org.junit.jupiter.api.Assertions.assertEquals("9876543210", request.getTrackValue());
        org.junit.jupiter.api.Assertions.assertEquals("2016-09-02", request.getFromDate());
        org.junit.jupiter.api.Assertions.assertEquals("2016-09-06", request.getToDate());
    }

    // --- GET /transaction-status/{trackType}/{trackValue} -----------------------

    @Test
    void getTransactionStatus_200_exactEnvelope() throws Exception {
        when(transactionStatusService.getTransactionStatus(any()))
                .thenReturn(successResponse());

        mockMvc.perform(get("/api/v1/billavenue/transaction-status/"
                        + "TRANS_REF_ID/CC013194BAAE00044817"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Transaction status retrieved successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void getTransactionStatus_buildsRequestWithOnlyPathVariables() throws Exception {
        when(transactionStatusService.getTransactionStatus(any()))
                .thenReturn(successResponse());

        mockMvc.perform(get("/api/v1/billavenue/transaction-status/"
                        + "REQUEST_ID/LIVERT02000012345678421913923201515"))
                .andExpect(status().isOk());

        final ArgumentCaptor<TransactionStatusRequest> captor =
                ArgumentCaptor.forClass(TransactionStatusRequest.class);
        verify(transactionStatusService).getTransactionStatus(captor.capture());
        final TransactionStatusRequest request = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("REQUEST_ID", request.getTrackType());
        org.junit.jupiter.api.Assertions.assertEquals(
                "LIVERT02000012345678421913923201515", request.getTrackValue());
        // legacy lines 38–40 set only the two path variables
        org.junit.jupiter.api.Assertions.assertNull(request.getFromDate());
        org.junit.jupiter.api.Assertions.assertNull(request.getToDate());
    }

    // --- error envelope --------------------------------------------------------

    @Test
    void serviceFailure_400_exactLegacyEnvelope() throws Exception {
        when(transactionStatusService.getTransactionStatus(any()))
                .thenThrow(new BillAvenueException(
                        "Failed to fetch transaction status: I/O error: connect timed out"));

        mockMvc.perform(post("/api/v1/billavenue/transaction-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trackType\":\"TRANS_REF_ID\","
                                + "\"trackValue\":\"CC013194BAAE00044817\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString(
                        "Failed to fetch transaction status")))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error", containsString(
                        "Failed to fetch transaction status")));
    }

    @Test
    void malformedJson_400_approvedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/transaction-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
    }
}
