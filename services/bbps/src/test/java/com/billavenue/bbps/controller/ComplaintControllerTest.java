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

import com.billavenue.bbps.dto.ComplaintRegistrationRequest;
import com.billavenue.bbps.dto.ComplaintRegistrationResponse;
import com.billavenue.bbps.dto.ComplaintTrackingRequest;
import com.billavenue.bbps.dto.ComplaintTrackingResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.ComplaintService;

/**
 * MockMvc contract tests for the three {@code /api/v1/billavenue/complaints}
 * routes — the <b>200-on-error</b> legacy contract (BEHAVIOR-MAP rows 16–18:
 * failures answer HTTP 200 with {@code ApiResponse.error(msg, error)} where
 * message and error differ), success envelope/message pins, body → DTO
 * mapping, and the approved 400 deviation for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ComplaintControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ComplaintController controller;

    @MockBean
    private ComplaintService complaintService;

    private ComplaintRegistrationResponse registrationResponse() {
        final ComplaintRegistrationResponse response = new ComplaintRegistrationResponse();
        response.setComplaintAssigned("OU12");
        response.setComplaintId("CC01FDB0334EB11");
        response.setResponseCode("000");
        response.setResponseReason("SUCCESS");
        return response;
    }

    private ComplaintTrackingResponse trackingResponse() {
        final ComplaintTrackingResponse response = new ComplaintTrackingResponse();
        response.setComplaintId("CC01FDB0334EB11");
        response.setComplaintRemarks("NA");
        response.setResponseCode("000");
        response.setResponseReason("SUCCESS");
        response.setComplaintStatus("ASSIGNED");
        return response;
    }

    // --- POST /register --------------------------------------------------------

    @Test
    void postRegister_200_exactEnvelope() throws Exception {
        when(complaintService.registerComplaint(any())).thenReturn(registrationResponse());

        mockMvc.perform(post("/api/v1/billavenue/complaints/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRefId\":\"CC015135BAAA92192259\","
                                + "\"complaintDesc\":\"Complaint initiated through API\","
                                + "\"complaintDisposition\":\"Amount deducted multiple times\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Complaint registered successfully"))
                .andExpect(jsonPath("$.data.complaintId").value("CC01FDB0334EB11"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void postRegister_failure_isStillHTTP200_errorEnvelope() throws Exception {
        when(complaintService.registerComplaint(any()))
                .thenThrow(new BillAvenueException("Failed to register complaint: timeout"));

        mockMvc.perform(post("/api/v1/billavenue/complaints/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRefId\":\"CC015135BAAA92192259\"}"))
                // legacy quirk: HTTP 200, NOT 4xx (frontend depends on it)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Failed to register complaint"))
                .andExpect(jsonPath("$.error",
                        containsString("Failed to register complaint")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void postRegister_bodyMappedToService() throws Exception {
        when(complaintService.registerComplaint(any())).thenReturn(registrationResponse());

        mockMvc.perform(post("/api/v1/billavenue/complaints/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRefId\":\"CC015135BAAA92192259\","
                                + "\"complaintType\":\"Transaction\","
                                + "\"customerMobile\":\"9876543210\"}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<ComplaintRegistrationRequest> captor =
                ArgumentCaptor.forClass(ComplaintRegistrationRequest.class);
        verify(complaintService).registerComplaint(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "CC015135BAAA92192259", captor.getValue().getTxnRefId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "Transaction", captor.getValue().getComplaintType());
        org.junit.jupiter.api.Assertions.assertEquals(
                "9876543210", captor.getValue().getCustomerMobile());
    }

    // --- POST /track -----------------------------------------------------------

    @Test
    void postTrack_200_exactEnvelope() throws Exception {
        when(complaintService.trackComplaint(any())).thenReturn(trackingResponse());

        mockMvc.perform(post("/api/v1/billavenue/complaints/track")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"complaintId\":\"CC01FDB0334EB11\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Complaint status retrieved successfully"))
                .andExpect(jsonPath("$.data.complaintId").value("CC01FDB0334EB11"))
                .andExpect(jsonPath("$.data.complaintStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void postTrack_failure_isStillHTTP200() throws Exception {
        when(complaintService.trackComplaint(any()))
                .thenThrow(new BillAvenueException("Failed to track complaint: timeout"));

        mockMvc.perform(post("/api/v1/billavenue/complaints/track")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"complaintId\":\"CC01FDB0334EB11\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Failed to track complaint"))
                .andExpect(jsonPath("$.error", containsString("Failed to track complaint")));
    }

    // --- GET /track/{complaintId} ----------------------------------------------

    @Test
    void getTrack_200_exactEnvelope_buildsOneFieldRequest() throws Exception {
        when(complaintService.trackComplaint(any())).thenReturn(trackingResponse());

        mockMvc.perform(get("/api/v1/billavenue/complaints/track/CC01FDB0334EB11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Complaint status retrieved successfully"))
                .andExpect(jsonPath("$.data.complaintStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.error").doesNotExist());

        final ArgumentCaptor<ComplaintTrackingRequest> captor =
                ArgumentCaptor.forClass(ComplaintTrackingRequest.class);
        verify(complaintService).trackComplaint(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "CC01FDB0334EB11", captor.getValue().getComplaintId());
    }

    @Test
    void getTrack_failure_isStillHTTP200() throws Exception {
        when(complaintService.trackComplaint(any()))
                .thenThrow(new BillAvenueException("Failed to track complaint: boom"));

        mockMvc.perform(get("/api/v1/billavenue/complaints/track/CC01FDB0334EB11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Failed to track complaint"))
                .andExpect(jsonPath("$.error", containsString("Failed to track complaint")));
    }

    // --- approved deviation ----------------------------------------------------

    @Test
    void malformedJson_400_approvedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/complaints/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
        verify(complaintService, never()).registerComplaint(any());
    }
}
