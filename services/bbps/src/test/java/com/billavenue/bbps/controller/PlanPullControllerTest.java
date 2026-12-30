package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

import com.billavenue.bbps.dto.PlanPullRequest;
import com.billavenue.bbps.dto.PlanPullResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.PlanPullService;

/**
 * MockMvc contract tests for {@code /api/v1/billavenue/plan-pull} (POST +
 * GET) — the <b>no-catch</b> legacy contract (BEHAVIOR-MAP rows 20–21:
 * {@code PlanPullController} has no try/catch, so a service failure becomes
 * <b>HTTP 400</b> via the global {@code BillAvenueException} handler with
 * message == error — deliberately NOT 200-on-error like
 * bill-validation/complaints), success envelope/message pins, GET one-element
 * mapping, and the approved 400 deviation for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PlanPullControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PlanPullService planPullService;

    private PlanPullResponse successResponse() {
        final PlanPullResponse response = new PlanPullResponse();
        response.setResponseCode("000");
        final PlanPullResponse.PlanDetail plan = new PlanPullResponse.PlanDetail();
        plan.setPlanId("1");
        plan.setBillerId("DISH00000NAT01");
        plan.setCategoryType("Type");
        plan.setAmountInRupees("500.0");
        plan.setStatus("ACTIVE");
        response.setPlanDetails(List.of(plan));
        return response;
    }

    // --- POST /plan-pull -------------------------------------------------------

    @Test
    void post_200_exactEnvelope() throws Exception {
        when(planPullService.getPlanDetails(any())).thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/plan-pull")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":[\"DISH00000NAT01\",\"ZEE500000NAT01\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Plan details retrieved successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.planDetails[0].planId").value("1"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void post_failure_isHTTP400_not200() throws Exception {
        when(planPullService.getPlanDetails(any()))
                .thenThrow(new BillAvenueException(
                        "Failed to fetch plan details: BillAvenue Error [P004]: "
                                + "No Data found!"));

        mockMvc.perform(post("/api/v1/billavenue/plan-pull")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":[\"ZEE500000NAT01\"]}"))
                // legacy: no try/catch → BillAvenueException handler → 400
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message",
                        containsString("Failed to fetch plan details")))
                // one-arg factory: message == error
                .andExpect(jsonPath("$.error",
                        containsString("Failed to fetch plan details")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void post_bodyMappedToService() throws Exception {
        when(planPullService.getPlanDetails(any())).thenReturn(successResponse());

        mockMvc.perform(post("/api/v1/billavenue/plan-pull")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":[\"DISH00000NAT01\"]}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<PlanPullRequest> captor =
                ArgumentCaptor.forClass(PlanPullRequest.class);
        verify(planPullService).getPlanDetails(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                List.of("DISH00000NAT01"), captor.getValue().getBillerId());
    }

    // --- GET /plan-pull/{billerId} ---------------------------------------------

    @Test
    void get_200_exactEnvelope_buildsOneElementList() throws Exception {
        when(planPullService.getPlanDetails(any())).thenReturn(successResponse());

        mockMvc.perform(get("/api/v1/billavenue/plan-pull/DISH00000NAT01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Plan details retrieved successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.error").doesNotExist());

        final ArgumentCaptor<PlanPullRequest> captor =
                ArgumentCaptor.forClass(PlanPullRequest.class);
        verify(planPullService).getPlanDetails(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                List.of("DISH00000NAT01"), captor.getValue().getBillerId());
    }

    @Test
    void get_failure_isHTTP400_not200() throws Exception {
        when(planPullService.getPlanDetails(any()))
                .thenThrow(new BillAvenueException(
                        "Failed to fetch plan details: BillAvenue returned error response"));

        mockMvc.perform(get("/api/v1/billavenue/plan-pull/ZEE500000NAT01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message",
                        containsString("Failed to fetch plan details")))
                .andExpect(jsonPath("$.error",
                        containsString("Failed to fetch plan details")));
    }

    // --- approved deviation ----------------------------------------------------

    @Test
    void malformedJson_400_approvedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/plan-pull")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
    }
}
