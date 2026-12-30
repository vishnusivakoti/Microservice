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
import com.billavenue.bbps.dto.BillValidationRequest;
import com.billavenue.bbps.dto.BillValidationResponse;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.exception.BillValidationNotSupportedException;
import com.billavenue.bbps.repository.BillerInfoRepository;

/**
 * Unit tests for {@link BillValidationService} — legacy behavior branches
 * with a mocked upstream (no network). Covers the outbound wire (form field
 * order, ver=1.0, URL per doc 3074), the doc-sample request/response shapes
 * (3078–3159), the agentId default (legacy line 43 → config), and the exact
 * legacy exception messages (line 105 incl. the re-wrapped empty-body path).
 */
@ExtendWith(MockitoExtension.class)
class BillValidationServiceTest {

    private static final String BASE_URL = "https://test.billavenue.com";
    private static final String VALIDATION_URL =
            BASE_URL + "/extBillValCntrl/billValidationRequest/xml";

    /** Doc request sample (3081–3111), declaration stripped. */
    private static final String DOC_REQ_BODY =
            "<billValidationRequest>"
            + "<agentId>CC01CC01513515340681</agentId>"
            + "<billerId>OTNS00005XXZ43</billerId>"
            + "<inputParams>"
            + "<input><paramName>a</paramName><paramValue>10</paramValue></input>"
            + "<input><paramName>a b</paramName><paramValue>20</paramValue></input>"
            + "<input><paramName>a b c</paramName><paramValue>30</paramValue></input>"
            + "<input><paramName>a b c d</paramName><paramValue>40</paramValue></input>"
            + "<input><paramName>a b c d e</paramName><paramValue>50</paramValue></input>"
            + "</inputParams></billValidationRequest>";

    /** Doc success response sample (3124–3150). */
    private static final String SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<billValidationResponse>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>Successful</responseReason>"
            + "<complianceCode></complianceCode>"
            + "<complianceReason></complianceReason>"
            + "<approvalRefNo>AB123456</approvalRefNo>"
            + "<additionalInfo>"
            + "<info><infoName>a</infoName><infoValue>10</infoValue></info>"
            + "<info><infoName>a b</infoName><infoValue>20</infoValue></info>"
            + "<info><infoName>a b c</infoName><infoValue>30</infoValue></info>"
            + "</additionalInfo>"
            + "</billValidationResponse>";

    /** Doc failure response sample (3153–3159). */
    private static final String FAILURE_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<billValidationResponse>"
            + "<responseCode>200</responseCode>"
            + "<responseReason>Failure</responseReason>"
            + "<complianceCode>BVR001</complianceCode>"
            + "<complianceReason>Incorrect / invalid customer account</complianceReason>"
            + "</billValidationResponse>";

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private BillerInfoRepository billerInfoRepository;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private BillValidationService service;
    private ValidationLinkStore validationLinkStore;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        validationLinkStore = new ValidationLinkStore();
        config = new BillAvenueConfig();
        config.setBaseUrl(BASE_URL);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        config.setAgentId("CC01CC01513515340681");
        service = new BillValidationService(config, encryptionService,
                new RequestIdGenerator(), restTemplate, billerInfoRepository,
                validationLinkStore);
    }

    private BillValidationRequest docRequest() {
        final BillValidationRequest request = new BillValidationRequest();
        request.setBillerId("OTNS00005XXZ43");
        final BillValidationRequest.InputParams params =
                new BillValidationRequest.InputParams();
        params.setInput(List.of(
                input("a", "10"), input("a b", "20"), input("a b c", "30"),
                input("a b c d", "40"), input("a b c d e", "50")));
        request.setInputParams(params);
        return request;
    }

    private BillValidationRequest.Input input(final String name, final String value) {
        final BillValidationRequest.Input input = new BillValidationRequest.Input();
        input.setParamName(name);
        input.setParamValue(value);
        return input;
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> formCaptor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }

    private void mockUpstream(final String plaintextResponse) {
        when(restTemplate.postForEntity(eq(VALIDATION_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(plaintextResponse,
                        config.getWorkingKey(), config.getIv())));
    }

    private String sentXml() {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(VALIDATION_URL), captor.capture(), eq(String.class));
        final String enc = captor.getValue().getBody().getFirst("encRequest");
        return encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
    }

    // --- outbound wire ---------------------------------------------------------

    @Test
    void wire_formFieldsInOrder_ver1_urlNoQueryString() {
        mockUpstream(SUCCESS_XML);

        service.validateBill(docRequest());

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(VALIDATION_URL), captor.capture(), eq(String.class));

        final MultiValueMap<String, String> form = captor.getValue().getBody();
        assertNotNull(form);
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List.copyOf(form.keySet()));
        assertEquals(config.getAccessCode(), form.getFirst("accessCode"));
        // doc 3051–3277 validation uses ver=1.0 (only complaints use 2.0)
        assertEquals("1.0", form.getFirst("ver"));
        assertEquals(config.getInstituteId(), form.getFirst("instituteId"));
        assertEquals(35, form.getFirst("requestId").length());

        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("application/x-www-form-urlencoded", headers.getContentType().toString());
        assertEquals(VALIDATION_URL, config.getBaseUrl() + "/extBillValCntrl/billValidationRequest/xml");
        assertTrue(VALIDATION_URL.indexOf('?') < 0);
    }

    @Test
    void request_docSampleShape_byteExact() {
        mockUpstream(SUCCESS_XML);

        service.validateBill(docRequest());

        assertEquals(DOC_REQ_BODY, sentXml());
    }

    @Test
    void agentId_defaultsFromConfig_whenNullOrEmpty() {
        mockUpstream(SUCCESS_XML);

        service.validateBill(docRequest()); // agentId null

        // legacy line 43 — default applied before marshalling
        assertTrue(sentXml().contains("<agentId>CC01CC01513515340681</agentId>"),
                "config agentId default expected");
    }

    @Test
    void agentId_clientValueWins_whenProvided() {
        mockUpstream(SUCCESS_XML);

        final BillValidationRequest request = docRequest();
        request.setAgentId("CC01CLIENTAGENT0000001");
        service.validateBill(request);

        final String xml = sentXml();
        assertTrue(xml.contains("<agentId>CC01CLIENTAGENT0000001</agentId>"), xml);
        assertTrue(!xml.contains("CC01CC01513515340681"), xml);
    }

    // --- response parsing ------------------------------------------------------

    @Test
    void successResponse_docSample_parses() {
        mockUpstream(SUCCESS_XML);

        final BillValidationResponse response = service.validateBill(docRequest());

        assertEquals("000", response.getResponseCode());
        assertEquals("Successful", response.getResponseReason());
        // doc sample has EMPTY elements → JAXB gives "" (not null)
        assertEquals("", response.getComplianceCode());
        assertEquals("", response.getComplianceReason());
        assertEquals("AB123456", response.getApprovalRefNo());
        assertNull(response.getBillerPlanResponseParam());
        assertNull(response.getErrorInfo());
        assertEquals(3, response.getAdditionalInfo().getInfo().size());
        assertEquals("a", response.getAdditionalInfo().getInfo().get(0).getInfoName());
        assertEquals("30", response.getAdditionalInfo().getInfo().get(2).getInfoValue());
    }

    @Test
    void failureResponse_docSample_parses() {
        mockUpstream(FAILURE_XML);

        final BillValidationResponse response = service.validateBill(docRequest());

        assertEquals("200", response.getResponseCode());
        assertEquals("Failure", response.getResponseReason());
        assertEquals("BVR001", response.getComplianceCode());
        assertEquals("Incorrect / invalid customer account", response.getComplianceReason());
        assertNull(response.getApprovalRefNo());
        assertNull(response.getAdditionalInfo());
    }

    @Test
    void billerPlanResponseParam_parses_planTypeFirst() {
        mockUpstream("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<billValidationResponse>"
                + "<responseCode>000</responseCode>"
                + "<responseReason>Successful</responseReason>"
                + "<billerPlanResponseParam><billerPlanInfo>"
                + "<planInfo><infoName>Plan_Id</infoName><infoValue>123</infoValue></planInfo>"
                + "<planInfo><infoName>Plan_Name</infoName><infoValue>Plan_123</infoValue></planInfo>"
                + "<planType>RECOMMENDED</planType>"
                + "</billerPlanInfo></billerPlanResponseParam>"
                + "</billValidationResponse>");

        final BillValidationResponse response = service.validateBill(docRequest());

        final BillValidationResponse.BillerPlanInfo info =
                response.getBillerPlanResponseParam().getBillerPlanInfo().get(0);
        assertEquals("RECOMMENDED", info.getPlanType());
        assertEquals(2, info.getPlanInfo().size());
        assertEquals("Plan_Id", info.getPlanInfo().get(0).getInfoName());
    }

    // --- legacy error behavior -------------------------------------------------

    @Test
    void emptyBody_wrapsExactLegacyMessage_singleAttempt() {
        // legacy lines 81–83 throw INSIDE the try → single catch re-wraps
        when(restTemplate.postForEntity(eq(VALIDATION_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(""));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateBill(docRequest()));
        // legacy line 105 prefix + line 82 message
        assertEquals("Failed to validate bill: Empty response received", ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    @Test
    void nullBody_wrapsLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(eq(VALIDATION_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok((String) null));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateBill(docRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to validate bill: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    @Test
    void upstreamFailure_wrapsExactLegacyMessage_singleAttempt_noRetry() {
        when(restTemplate.postForEntity(eq(VALIDATION_URL), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error: connect timed out"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateBill(docRequest()));
        // legacy line 105 — single attempt (no access-denied retry on this route)
        assertTrue(ex.getMessage().startsWith("Failed to validate bill: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    @Test
    void directDecrypt_noApiResponseUnwrap() {
        // legacy BillValidationService has NO <ApiResponse>/hex unwrap: an
        // HTML/wrapped body fails exactly like legacy (decrypt throws)
        when(restTemplate.postForEntity(eq(VALIDATION_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("<html><body>Service unavailable</body></html>"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.validateBill(docRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to validate bill: "),
                ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    // --- support gate (fix 3, user decision 2026-12-27) ------------------------

    private BillerInfo cachedBiller(final String supportValidation) {
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("OTNS00005XXZ43");
        biller.setBillerName("Test Biller");
        biller.setBillerSupportBillValidation(supportValidation);
        return biller;
    }

    @Test
    void gate_notSupportedCachedBiller_throwsCustomException_beforeAnyUpstreamCall() {
        when(billerInfoRepository.findById("OTNS00005XXZ43"))
                .thenReturn(java.util.Optional.of(cachedBiller("NOT_SUPPORTED")));

        final BillValidationNotSupportedException ex =
                assertThrows(BillValidationNotSupportedException.class,
                        () -> service.validateBill(docRequest()));

        assertEquals("Bill validation is not supported for biller: OTNS00005XXZ43",
                ex.getMessage());
        // rejected BEFORE the legacy try/catch → no upstream call, no wrap
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void gate_notSupportedMatchIsCaseInsensitive() {
        when(billerInfoRepository.findById("OTNS00005XXZ43"))
                .thenReturn(java.util.Optional.of(cachedBiller("not_supported")));

        assertThrows(BillValidationNotSupportedException.class,
                () -> service.validateBill(docRequest()));
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void gate_cacheMiss_passesThroughToUpstream_VE006PathIntact() {
        when(billerInfoRepository.findById("OTNS00005XXZ43"))
                .thenReturn(java.util.Optional.empty());
        mockUpstream(SUCCESS_XML);

        final BillValidationResponse response = service.validateBill(docRequest());

        assertEquals("000", response.getResponseCode());
        verify(restTemplate).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    @Test
    void gate_cachedBillerWithSupport_passesThroughToUpstream() {
        when(billerInfoRepository.findById("OTNS00005XXZ43"))
                .thenReturn(java.util.Optional.of(cachedBiller("OPTIONAL")));
        mockUpstream(SUCCESS_XML);

        final BillValidationResponse response = service.validateBill(docRequest());

        assertEquals("000", response.getResponseCode());
        verify(restTemplate).postForEntity(eq(VALIDATION_URL), any(), eq(String.class));
    }

    // --- validation→payment link (E136 fix, live-proven 2026-12-28) ----------

    @Test
    void successfulValidation_storesLinkForPayment() {
        mockUpstream(SUCCESS_XML);

        final BillValidationRequest request = docRequest();
        service.validateBill(request);

        final String stored = validationLinkStore.find(
                "CC01CC01513515340681",
                "OTNS00005XXZ43",
                ValidationLinkStore.signature(
                        request.getInputParams().getInput(),
                        BillValidationRequest.Input::getParamName,
                        BillValidationRequest.Input::getParamValue));
        assertNotNull(stored, "a 000 validation must be remembered for the payment");
        assertEquals(35, stored.length());
    }

    @Test
    void failedValidation_neverStored() {
        mockUpstream(FAILURE_XML);

        final BillValidationRequest request = docRequest();
        service.validateBill(request);

        assertNull(validationLinkStore.find(
                "CC01CC01513515340681",
                "OTNS00005XXZ43",
                ValidationLinkStore.signature(
                        request.getInputParams().getInput(),
                        BillValidationRequest.Input::getParamName,
                        BillValidationRequest.Input::getParamValue)),
                "a failed validation must not be linkable to a payment");
    }
}
