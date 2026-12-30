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

import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.MnpRequest;
import com.billavenue.bbps.dto.MnpResponse;
import com.billavenue.bbps.dto.PrepaidPaymentRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationResponse;
import com.billavenue.bbps.dto.RechargePlanRequest;
import com.billavenue.bbps.dto.RechargePlanResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.PrepaidService;

/**
 * MockMvc contract tests for the four {@code /api/v1/billavenue/prepaid}
 * routes (BEHAVIOR-MAP rows 22–25): exact success envelopes/messages, the
 * legacy <b>200-on-error</b> contract on every route (message ≠ error, two-arg
 * factory), body → DTO mapping (incl. the capitalized MNP keys), and the
 * approved 400 deviation for malformed JSON.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PrepaidControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PrepaidService prepaidService;

    // --- 22: /prepaid/mnp ----------------------------------------------------

    private static final String MNP_BODY =
            "{\"CorporateNo\":\"2019051411574824530744522\","
            + "\"MobileNo\":\"9045216672\","
            + "\"SystemReferenceNo\":\"CC01ABD87677\","
            + "\"APIChecksum\":\"4bfa342153e35432bfd6c0b60ebf5d4a\"}";

    private MnpResponse mnpResponse() {
        final MnpResponse response = new MnpResponse();
        response.setResponseCode("000");
        response.setResponseReason("Successful");
        response.setMobileNo("9045216672");
        response.setCorpRefNo("SMNP0000044445");
        response.setCurrentOperator("DOCOMO");
        response.setPorted(Boolean.FALSE);
        return response;
    }

    @Test
    void mnp_200_exactEnvelope() throws Exception {
        when(prepaidService.checkMnp(any())).thenReturn(mnpResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/mnp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MNP_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("MNP check completed successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.CorpRefNo").value("SMNP0000044445"))
                .andExpect(jsonPath("$.data.Ported").value(false))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void mnp_failure_isStillHTTP200_errorEnvelope() throws Exception {
        when(prepaidService.checkMnp(any()))
                .thenThrow(new BillAvenueException("Failed to check MNP: boom"));

        mockMvc.perform(post("/api/v1/billavenue/prepaid/mnp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MNP_BODY))
                // legacy quirk: HTTP 200, NOT 4xx (BEHAVIOR-MAP row 22)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("MNP check failed"))
                .andExpect(jsonPath("$.error", containsString("Failed to check MNP")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void mnp_bodyMappedToService_capitalizedKeys() throws Exception {
        when(prepaidService.checkMnp(any())).thenReturn(mnpResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/mnp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MNP_BODY))
                .andExpect(status().isOk());

        final ArgumentCaptor<MnpRequest> captor = ArgumentCaptor.forClass(MnpRequest.class);
        verify(prepaidService).checkMnp(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "2019051411574824530744522", captor.getValue().getCorporateNo());
        org.junit.jupiter.api.Assertions.assertEquals(
                "9045216672", captor.getValue().getMobileNo());
        org.junit.jupiter.api.Assertions.assertEquals(
                "CC01ABD87677", captor.getValue().getSystemReferenceNo());
        org.junit.jupiter.api.Assertions.assertEquals(
                "4bfa342153e35432bfd6c0b60ebf5d4a", captor.getValue().getAPIChecksum());
    }

    // --- 23: /prepaid/plans --------------------------------------------------

    private static final String PLANS_BODY =
            "{\"billerId\":\"BILAVVODA00001\",\"circle\":\"MUMBAI\"}";

    private RechargePlanResponse plansResponse() {
        final RechargePlanResponse response = new RechargePlanResponse();
        response.setResponseCode("000");
        response.setResponseReason("Success");
        final RechargePlanResponse.PlanDetail plan = new RechargePlanResponse.PlanDetail();
        plan.setAmount("22");
        plan.setValidity("1 Day");
        final RechargePlanResponse.RechargePlan planList =
                new RechargePlanResponse.RechargePlan();
        planList.setRechargePlansDetails(java.util.List.of(plan));
        response.setRechargePlan(planList);
        return response;
    }

    @Test
    void plans_200_exactEnvelope() throws Exception {
        when(prepaidService.fetchPlans(any())).thenReturn(plansResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/plans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PLANS_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Recharge plans fetched successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath(
                        "$.data.rechargePlan.rechargePlansDetails[0].amount").value("22"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void plans_failure_isStillHTTP200_errorEnvelope() throws Exception {
        when(prepaidService.fetchPlans(any()))
                .thenThrow(new BillAvenueException("Failed to fetch plans: boom"));

        mockMvc.perform(post("/api/v1/billavenue/prepaid/plans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PLANS_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Failed to fetch plans"))
                .andExpect(jsonPath("$.error", containsString("Failed to fetch plans")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void plans_bodyMappedToService() throws Exception {
        when(prepaidService.fetchPlans(any())).thenReturn(plansResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/plans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PLANS_BODY))
                .andExpect(status().isOk());

        final ArgumentCaptor<RechargePlanRequest> captor =
                ArgumentCaptor.forClass(RechargePlanRequest.class);
        verify(prepaidService).fetchPlans(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "BILAVVODA00001", captor.getValue().getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "MUMBAI", captor.getValue().getCircle());
    }

    // --- 24: /prepaid/validate ----------------------------------------------

    private static final String VALIDATE_BODY =
            "{\"agentId\":\"CC01CC01513515340681\","
            + "\"billerId\":\"BILAVAIRTEL001\","
            + "\"rechargeAmount\":\"1000\","
            + "\"inputParam\":\"9922955000\","
            + "\"isSpecial\":\"N\"}";

    private PrepaidRechargeValidationResponse validationResponse() {
        final PrepaidRechargeValidationResponse response =
                new PrepaidRechargeValidationResponse();
        response.setResponseCode("000");
        response.setResponseReason("Successful");
        response.setRefId("XYZVAL40MNPREQ0000SSJ00000000000A02");
        response.setTxnRefId("CC013255BAAB00061173");
        response.setInputParam("9922955000");
        response.setRechargeAmount("1000");
        return response;
    }

    @Test
    void validate_200_exactEnvelope() throws Exception {
        when(prepaidService.validateRecharge(any())).thenReturn(validationResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALIDATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Recharge validation completed successfully"))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.txnRefId").value("CC013255BAAB00061173"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void validate_failure_isStillHTTP200_errorEnvelope() throws Exception {
        when(prepaidService.validateRecharge(any()))
                .thenThrow(new BillAvenueException("Failed to validate recharge: boom"));

        mockMvc.perform(post("/api/v1/billavenue/prepaid/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALIDATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Failed to validate recharge"))
                .andExpect(jsonPath("$.error",
                        containsString("Failed to validate recharge")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void validate_bodyMappedToService() throws Exception {
        when(prepaidService.validateRecharge(any())).thenReturn(validationResponse());

        mockMvc.perform(post("/api/v1/billavenue/prepaid/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALIDATE_BODY))
                .andExpect(status().isOk());

        final ArgumentCaptor<PrepaidRechargeValidationRequest> captor =
                ArgumentCaptor.forClass(PrepaidRechargeValidationRequest.class);
        verify(prepaidService).validateRecharge(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "CC01CC01513515340681", captor.getValue().getAgentId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "BILAVAIRTEL001", captor.getValue().getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "1000", captor.getValue().getRechargeAmount());
        org.junit.jupiter.api.Assertions.assertEquals(
                "9922955000", captor.getValue().getInputParam());
        org.junit.jupiter.api.Assertions.assertEquals(
                "N", captor.getValue().getIsSpecial());
    }

    // --- 25: /prepaid/payment-request ---------------------------------------

    private static final String PAYMENT_REQUEST_BODY =
            "{\"billerId\":\"BILAVAIRTEL001\",\"mobileNumber\":\"9870456000\","
            + "\"amount\":\"10000\",\"customerMobile\":\"9898990084\","
            + "\"circle\":\"MUMBAI\",\"location\":\"MUM\",\"planId\":\"303\"}";

    @Test
    void paymentRequest_200_exactEnvelope() throws Exception {
        final BillPaymentRequest built = new BillPaymentRequest();
        built.setBillerId("BILAVAIRTEL001");
        when(prepaidService.generatePrepaidPaymentRequest(any())).thenReturn(built);

        mockMvc.perform(post("/api/v1/billavenue/prepaid/payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYMENT_REQUEST_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Payment request generated successfully"))
                .andExpect(jsonPath("$.data.billerId").value("BILAVAIRTEL001"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void paymentRequest_failure_isStillHTTP200_errorEnvelope() throws Exception {
        // legacy: Long.parseLong("abc") throws OUTSIDE any service try → the
        // controller catch turns it into the 200-on-error envelope
        when(prepaidService.generatePrepaidPaymentRequest(any()))
                .thenThrow(new NumberFormatException(
                        "For input string: \"abc\""));

        mockMvc.perform(post("/api/v1/billavenue/prepaid/payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYMENT_REQUEST_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Failed to generate payment request"))
                .andExpect(jsonPath("$.error", containsString("For input string")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void paymentRequest_bodyMappedToService() throws Exception {
        final BillPaymentRequest built = new BillPaymentRequest();
        when(prepaidService.generatePrepaidPaymentRequest(any())).thenReturn(built);

        mockMvc.perform(post("/api/v1/billavenue/prepaid/payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYMENT_REQUEST_BODY))
                .andExpect(status().isOk());

        final ArgumentCaptor<PrepaidPaymentRequest> captor =
                ArgumentCaptor.forClass(PrepaidPaymentRequest.class);
        verify(prepaidService).generatePrepaidPaymentRequest(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "BILAVAIRTEL001", captor.getValue().getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "9870456000", captor.getValue().getMobileNumber());
        org.junit.jupiter.api.Assertions.assertEquals(
                "10000", captor.getValue().getAmount());
        org.junit.jupiter.api.Assertions.assertEquals(
                "MUMBAI", captor.getValue().getCircle());
        org.junit.jupiter.api.Assertions.assertEquals(
                "MUM", captor.getValue().getLocation());
        org.junit.jupiter.api.Assertions.assertEquals(
                "303", captor.getValue().getPlanId());
    }

    @Test
    void paymentRequest_clientInputParamsMappedToService() throws Exception {
        final BillPaymentRequest built = new BillPaymentRequest();
        when(prepaidService.generatePrepaidPaymentRequest(any())).thenReturn(built);

        // additive superset body — DTH shape (CustomerId, no mobileNumber)
        final String body = "{\"billerId\":\"DUMMY0000DIG05\","
                + "\"customerMobile\":\"9898990084\",\"amount\":12300,"
                + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                + "\"paramValue\":\"h696077\"}]}}";

        mockMvc.perform(post("/api/v1/billavenue/prepaid/payment-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        final ArgumentCaptor<PrepaidPaymentRequest> captor =
                ArgumentCaptor.forClass(PrepaidPaymentRequest.class);
        verify(prepaidService).generatePrepaidPaymentRequest(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "DUMMY0000DIG05", captor.getValue().getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(
                "12300", captor.getValue().getAmount(), "number coerced to String");
        org.junit.jupiter.api.Assertions.assertEquals(1,
                captor.getValue().getInputParams().getInput().size());
        org.junit.jupiter.api.Assertions.assertEquals(
                "CustomerId",
                captor.getValue().getInputParams().getInput().get(0).getParamName());
        org.junit.jupiter.api.Assertions.assertEquals(
                "h696077",
                captor.getValue().getInputParams().getInput().get(0).getParamValue());
    }

    // --- approved deviation (all four routes) -------------------------------

    @Test
    void malformedJson_is400_neverReachesService() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/prepaid/mnp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
        verify(prepaidService, never()).checkMnp(any());
        verify(prepaidService, never()).fetchPlans(any());
        verify(prepaidService, never()).validateRecharge(any());
        verify(prepaidService, never()).generatePrepaidPaymentRequest(any());
    }
}
