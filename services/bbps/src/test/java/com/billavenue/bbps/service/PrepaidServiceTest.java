package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.MnpRequest;
import com.billavenue.bbps.dto.MnpResponse;
import com.billavenue.bbps.dto.PrepaidPaymentRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationResponse;
import com.billavenue.bbps.dto.RechargePlanRequest;
import com.billavenue.bbps.dto.RechargePlanResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link PrepaidService} — prepaid MNP / Recharge Plans /
 * Recharge Validation upstream wires (doc Prepaid Recharge v2.4.1 §2–4) and
 * the local payment-request builder (legacy {@code PrepaidService} 1:1).
 */
@ExtendWith(MockitoExtension.class)
class PrepaidServiceTest {

    private static final String BASE = "http://localhost:9";
    private static final String AGENT_ID = "CC01CC01513515340681";

    private static final String MNP_JSON_RESPONSE =
            "{\"MobileNo\":\"9045216672\",\"SystemReferenceNo\":\"CC01ABD87677\","
            + "\"CorpRefNo\":\"SMNP0000044445\",\"CurrentOperator\":\"DOCOMO\","
            + "\"CurrentLocation\":\"Uttar Pradesh (West)\",\"PreviousOperator\":\"\","
            + "\"PreviousLocation\":\"\",\"Ported\":false,\"Charged\":\"0.0500\","
            + "\"Error\":\"\"}";

    private static final String PLANS_JSON_RESPONSE =
            "{\"responseCode\":\"000\",\"responseReason\":\"Success\",\"rechargePlan\":{"
            + "\"rechargePlansDetails\":[{\"amount\":\"22\","
            + "\"description\":\"Get 1 GB Data. No Service Validity.\","
            + "\"locationName\":\"Mumbai\",\"planName\":\"Data\","
            + "\"serviceProviderName\":\"Vi\",\"talktime\":\"0.00\","
            + "\"validity\":\"1 Day\"},{\"amount\":\"33\","
            + "\"description\":\"Get 2 GB Data. No Service Validity.\","
            + "\"locationName\":\"Mumbai\",\"planName\":\"Data\","
            + "\"serviceProviderName\":\"Vi\",\"talktime\":\"0.00\","
            + "\"validity\":\"2 Days\"}]}}";

    private static final String VALIDATION_JSON_RESPONSE =
            "{\"responseCode\":\"000\",\"responseReason\":\"Successful\","
            + "\"refId\":\"XYZVAL40MNPREQ0000SSJ00000000000A02\","
            + "\"txnRefId\":\"CC013255BAAB00061173\","
            + "\"inputParam\":\"9922955000\","
            + "\"agentId\":\"CC01CC01513515340681\",\"rechargeAmount\":\"1000\"}";

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private ObjectMapper objectMapper;
    private PrepaidService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        objectMapper = new ObjectMapper();
        config = new BillAvenueConfig();
        config.setAgentId(AGENT_ID);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        config.setBaseUrl(BASE);
        config.setDefaultDeviceIp("192.168.2.183");
        config.setDefaultDeviceMac("01-23-45-67-89-ab");
        service = new PrepaidService(config, encryptionService,
                new RequestIdGenerator(), restTemplate, objectMapper);
    }

    // --- upstream wire (shared by all three CU calls) ------------------------

    @SuppressWarnings("unchecked")
    private String sentField(final String name) {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));
        return captor.getValue().getBody().getFirst(name);
    }

    private void assertEnvelopeShape(final String url) {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq(url), captor.capture(), eq(String.class));
        final MultiValueMap<String, String> body = captor.getValue().getBody();
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List.copyOf(body.keySet()), "form field order (legacy)");
        assertEquals("1.0", body.getFirst("ver"));
        assertEquals("TESTACCESSCODE0001", body.getFirst("accessCode"));
        assertEquals("TESTINSTITUTE01", body.getFirst("instituteId"));
        assertEquals(35, body.getFirst("requestId").length(), "35-char requestId");
        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("application/x-www-form-urlencoded", headers.getContentType().toString());
    }

    private String sentJson() {
        return encryptionService.decrypt(sentField("encRequest"),
                config.getWorkingKey(), config.getIv());
    }

    // --- 2. MNP --------------------------------------------------------------

    @Test
    void mnp_urlEnvelopeAndJsonRequestBytes() throws IOException {
        final MnpRequest request = new MnpRequest();
        request.setCorporateNo("2019051411574824530744522");
        request.setMobileNo("9045216672");
        request.setSystemReferenceNo("CC01ABD87677");
        request.setAPIChecksum("4bfa342153e35432bfd6c0b60ebf5d4a");
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(
                        MNP_JSON_RESPONSE, config.getWorkingKey(), config.getIv())));

        final MnpResponse response = service.checkMnp(request);

        assertEnvelopeShape(BASE + "/extMnp/mnpRequest/json");
        // doc 2.5 sample bytes (spaces stripped) — declaration order pinned
        assertEquals("{\"CorporateNo\":\"2019051411574824530744522\","
                + "\"MobileNo\":\"9045216672\","
                + "\"SystemReferenceNo\":\"CC01ABD87677\","
                + "\"APIChecksum\":\"4bfa342153e35432bfd6c0b60ebf5d4a\"}",
                sentJson());
        assertEquals("SMNP0000044445", response.getCorpRefNo());
        assertEquals(Boolean.FALSE, response.getPorted());
        assertEquals("0.0500", response.getCharged());
    }

    @Test
    void mnp_plainJsonResponse_isSniffedWithoutDecrypt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(MNP_JSON_RESPONSE));

        final MnpRequest request = new MnpRequest();
        request.setMobileNo("9045216672");

        final MnpResponse response = service.checkMnp(request);

        assertEquals("DOCOMO", response.getCurrentOperator());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void mnp_emptyBody_wrapsExactLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(""));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.checkMnp(new MnpRequest()));

        assertEquals("Failed to check MNP: Empty response received", ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void mnp_upstreamFailure_wrapsExactLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new RuntimeException("boom"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.checkMnp(new MnpRequest()));

        assertEquals("Failed to check MNP: boom", ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    // --- 3. Recharge Plans ---------------------------------------------------

    @Test
    void plans_urlEnvelopeAndJsonRequestBytes() throws IOException {
        final RechargePlanRequest request = new RechargePlanRequest();
        request.setBillerId("BILAVVODA00001");
        request.setCircle("MUMBAI");
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(
                        PLANS_JSON_RESPONSE, config.getWorkingKey(), config.getIv())));

        final RechargePlanResponse response = service.fetchPlans(request);

        assertEnvelopeShape(BASE + "/extFetchPlans/fetchPlansRequest/json");
        // doc 3.5 sample bytes
        assertEquals("{\"billerId\":\"BILAVVODA00001\",\"circle\":\"MUMBAI\"}",
                sentJson());
        assertEquals("000", response.getResponseCode());
        assertEquals(2, response.getRechargePlan().getRechargePlansDetails().size());
        assertEquals("22", response.getRechargePlan().getRechargePlansDetails().get(0).getAmount());
        assertEquals("2 Days",
                response.getRechargePlan().getRechargePlansDetails().get(1).getValidity());
    }

    @Test
    void plans_plainJsonResponse_isSniffedWithoutDecrypt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(PLANS_JSON_RESPONSE));

        final RechargePlanResponse response = service.fetchPlans(new RechargePlanRequest());

        assertEquals("Success", response.getResponseReason());
    }

    @Test
    void plans_emptyBody_wrapsExactLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok((String) null));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchPlans(new RechargePlanRequest()));

        assertEquals("Failed to fetch plans: Empty response received", ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void plans_errorResponse_parsesErrorInfo() throws IOException {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(
                        "{\"responseCode\":\"200\",\"responseReason\":\"Failure\","
                                + "\"errorInfo\":{\"error\":[{\"errorCode\":\"P004\","
                                + "\"errorMessage\":\"No Data found!\"}]}}",
                        config.getWorkingKey(), config.getIv())));

        final RechargePlanResponse response = service.fetchPlans(new RechargePlanRequest());

        assertEquals("200", response.getResponseCode());
        assertEquals("P004", response.getErrorInfo().getError().get(0).getErrorCode());
        assertNull(response.getRechargePlan());
    }

    // --- 4. Prepaid Validation ----------------------------------------------

    @Test
    void validate_urlEnvelopeAndJsonRequestBytes() throws IOException {
        final PrepaidRechargeValidationRequest request = new PrepaidRechargeValidationRequest();
        request.setAgentId(AGENT_ID);
        request.setBillerId("BILAVAIRTEL001");
        request.setRechargeAmount("1000");
        request.setInputParam("9922955000");
        request.setIsSpecial("N");
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(
                        VALIDATION_JSON_RESPONSE, config.getWorkingKey(), config.getIv())));

        final PrepaidRechargeValidationResponse response = service.validateRecharge(request);

        assertEnvelopeShape(BASE
                + "/prepaidRechargeValidation/prepaidRechargeValidationRequest/json");
        // doc 4.5 sample shape (legacy sends strings — doc shows bare numbers:
        // pinned as a doc gap in PrepaidByteCompatTest)
        assertEquals("{\"agentId\":\"CC01CC01513515340681\","
                + "\"billerId\":\"BILAVAIRTEL001\","
                + "\"rechargeAmount\":\"1000\","
                + "\"inputParam\":\"9922955000\","
                + "\"isSpecial\":\"N\"}", sentJson());
        assertEquals("000", response.getResponseCode());
        assertEquals("XYZVAL40MNPREQ0000SSJ00000000000A02", response.getRefId());
        assertEquals("CC013255BAAB00061173", response.getTxnRefId());
        assertEquals("1000", response.getRechargeAmount());
    }

    @Test
    void validate_plainJsonResponse_isSniffedWithoutDecrypt() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(VALIDATION_JSON_RESPONSE));

        final PrepaidRechargeValidationResponse response =
                service.validateRecharge(new PrepaidRechargeValidationRequest());

        assertEquals("Successful", response.getResponseReason());
    }

    @Test
    void validate_emptyBody_wrapsExactLegacyMessage_singleAttempt() {
        // legacy checks isEmpty() BEFORE the trim/sniff (PrepaidService:200) —
        // "" is empty; a whitespace body (" ") is NOT and would travel down
        // the decrypt path exactly as legacy does (not pinned here)
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(""));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateRecharge(new PrepaidRechargeValidationRequest()));

        assertEquals("Failed to validate recharge: Empty response received", ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void validate_upstreamFailure_wrapsExactLegacyMessage() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new RuntimeException("cu down"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateRecharge(new PrepaidRechargeValidationRequest()));

        assertEquals("Failed to validate recharge: cu down", ex.getMessage());
    }

    // --- local payment-request builder (no CU call) -------------------------

    private PrepaidPaymentRequest prepaidPayment(final String circle, final String location,
                                                 final String planId) {
        final PrepaidPaymentRequest request = new PrepaidPaymentRequest();
        request.setBillerId("BILAVAIRTEL001");
        request.setMobileNumber("9870456000");
        request.setAmount("10000");
        request.setCustomerMobile("9898990084");
        request.setCircle(circle);
        request.setLocation(location);
        request.setPlanId(planId);
        return request;
    }

    @Test
    void paymentRequest_fullBuilder_matchesLegacyShape() {
        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(
                prepaidPayment("MUMBAI", "MUM", "303"));

        assertEquals(AGENT_ID, built.getAgentId(), "P1: config agentId (same env value)");
        assertEquals("BILAVAIRTEL001", built.getBillerId());
        assertEquals(Boolean.TRUE, built.getBillerAdhoc());
        assertEquals("192.168.2.183", built.getAgentDeviceInfo().getIp(), "P2: config ip");
        assertEquals("01-23-45-67-89-ab", built.getAgentDeviceInfo().getMac(), "P2: config mac");
        assertEquals("AGT", built.getAgentDeviceInfo().getInitChannel());
        assertEquals(10000L, built.getAmountInfo().getAmount());
        assertEquals(356, built.getAmountInfo().getCurrency());
        assertEquals(0, built.getAmountInfo().getCustConvFee());
        assertEquals("0", built.getAmountInfo().getCCF1());
        assertTrue(built.getAmountInfo().getAmountTags().isEmpty(), "legacy empty amountTags");
        assertEquals("9898990084", built.getCustomerInfo().getCustomerMobile());

        final List<BillPaymentRequest.Input> inputs = built.getInputParams().getInput();
        assertEquals(4, inputs.size());
        assertEquals("Mobile Number", inputs.get(0).getParamName());
        assertEquals("9870456000", inputs.get(0).getParamValue());
        assertEquals("Circle", inputs.get(1).getParamName());
        assertEquals("MUMBAI", inputs.get(1).getParamValue());
        assertEquals("Location", inputs.get(2).getParamName());
        assertEquals("MUM", inputs.get(2).getParamValue());
        assertEquals("Id", inputs.get(3).getParamName());
        assertEquals("303", inputs.get(3).getParamValue());

        assertNotNull(built.getPaymentRefId(), "circle present → paymentRefId set");
        assertEquals(32, built.getPaymentRefId().length(), "UUID hex, 32 chars (legacy)");

        assertEquals("Cash", built.getPaymentMethod().getPaymentMode());
        assertEquals("N", built.getPaymentMethod().getQuickPay());
        assertEquals("N", built.getPaymentMethod().getSplitPay());
        assertEquals(1, built.getPaymentInfo().getInfo().size());
        assertEquals("Remarks", built.getPaymentInfo().getInfo().get(0).getInfoName());
        assertEquals("Received", built.getPaymentInfo().getInfo().get(0).getInfoValue());
        assertNull(built.getBillerResponse(), "builder never fills billerResponse");
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void paymentRequest_withoutCircle_paymentRefIdIsNull_andOnlyMobileInput() {
        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(
                prepaidPayment(null, null, null));

        assertNull(built.getPaymentRefId(), "legacy sets paymentRefId ONLY with a circle");
        assertEquals(1, built.getInputParams().getInput().size());
        assertEquals("Mobile Number", built.getInputParams().getInput().get(0).getParamName());
    }

    @Test
    void paymentRequest_blankCircle_skipped_likeNull() {
        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(
                prepaidPayment("", "MUM", ""));

        assertNull(built.getPaymentRefId());
        assertEquals(2, built.getInputParams().getInput().size());
        assertEquals("Location", built.getInputParams().getInput().get(1).getParamName());
    }

    @Test
    void paymentRequest_nonNumericAmount_throwsNumberFormat_likeLegacy() {
        final PrepaidPaymentRequest request = prepaidPayment(null, null, null);
        request.setAmount("abc");

        final NumberFormatException ex = assertThrows(NumberFormatException.class,
                () -> service.generatePrepaidPaymentRequest(request));

        assertNotNull(ex.getMessage());
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    // --- additive inputParams passthrough (superset, 2026-12-28) -----------

    @Test
    void paymentRequest_clientInputParams_replaceFixedSet_dthCustomerId() {
        // DTH billers need CustomerId — legacy's fixed set can only say
        // "Mobile Number" and the CU answers E135 without the real param
        final PrepaidPaymentRequest request = prepaidPayment(null, null, null);
        final PrepaidPaymentRequest.InputParams params =
                new PrepaidPaymentRequest.InputParams();
        final PrepaidPaymentRequest.Input customerId =
                new PrepaidPaymentRequest.Input();
        customerId.setParamName("CustomerId");
        customerId.setParamValue("h696077");
        params.setInput(java.util.List.of(customerId));
        request.setInputParams(params);

        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(request);

        final List<BillPaymentRequest.Input> inputs = built.getInputParams().getInput();
        assertEquals(1, inputs.size(), "client list replaces the fixed set");
        assertEquals("CustomerId", inputs.get(0).getParamName());
        assertEquals("h696077", inputs.get(0).getParamValue());
        assertNull(built.getPaymentRefId(), "no circle → no UUID (legacy rule)");
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void paymentRequest_emptyClientInputParams_fallBackToLegacyFixedSet() {
        final PrepaidPaymentRequest request = prepaidPayment(null, null, null);
        request.setInputParams(new PrepaidPaymentRequest.InputParams()); // input null

        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(request);

        assertEquals(1, built.getInputParams().getInput().size());
        assertEquals("Mobile Number", built.getInputParams().getInput().get(0).getParamName());
        assertEquals("9870456000", built.getInputParams().getInput().get(0).getParamValue());
    }

    @Test
    void paymentRequest_clientInputParamsWithCircle_stillSetsUuidPaymentRefId() {
        final PrepaidPaymentRequest request = prepaidPayment("MUMBAI", null, null);
        final PrepaidPaymentRequest.InputParams params =
                new PrepaidPaymentRequest.InputParams();
        final PrepaidPaymentRequest.Input customerId =
                new PrepaidPaymentRequest.Input();
        customerId.setParamName("CustomerId");
        customerId.setParamValue("h696077");
        params.setInput(java.util.List.of(customerId));
        request.setInputParams(params);

        final BillPaymentRequest built = service.generatePrepaidPaymentRequest(request);

        // inputs = client's only (passthrough wins), but the circle →
        // 32-char UUID paymentRefId quirk is keyed on the field, not the
        // input source — kept from the restructure
        assertEquals(1, built.getInputParams().getInput().size());
        assertEquals("CustomerId", built.getInputParams().getInput().get(0).getParamName());
        assertNotNull(built.getPaymentRefId());
        assertEquals(32, built.getPaymentRefId().length());
    }

    @Test
    void sentField_accessCodeIsFormEncoded_notQueryString() {
        // the envelope lives in the BODY for these three routes (legacy lines
        // 60-64/123-127/186-190) — assert no query string on the URL
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(MNP_JSON_RESPONSE));

        service.checkMnp(new MnpRequest());

        final ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), any(), eq(String.class));
        assertTrue(!urlCaptor.getValue().contains("?"),
                "no query string — form body carries the envelope: " + urlCaptor.getValue());
    }
}
