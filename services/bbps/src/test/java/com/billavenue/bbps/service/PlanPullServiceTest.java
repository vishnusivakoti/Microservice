package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.PlanPullRequest;
import com.billavenue.bbps.dto.PlanPullResponse;
import com.billavenue.bbps.exception.BillAvenueException;

/**
 * Unit tests for {@link PlanPullService} — the Biller-Info wire style (URL
 * query string + raw text/plain encrypted body), the {@code <ApiResponse>}
 * unwrap, and the legacy {@code <errorInfo>} substring sniffing (including
 * the {@code <billerInfoResponse>} copy-paste bug), all with a mocked
 * upstream. Doc BBPS v2.8.5 3279–3554.
 */
@ExtendWith(MockitoExtension.class)
class PlanPullServiceTest {

    private static final String BASE_URL = "https://test.billavenue.com";
    private static final String PATH = "/extPlanMDM/planMdmRequest/xml";

    /** Doc request sample (3289–3292), declaration stripped. */
    private static final String DOC_REQ_BODY =
            "<planDetailsRequest>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<billerId>ZEE500000NAT01</billerId>"
            + "</planDetailsRequest>";

    /** Doc success response sample (3296–3338). */
    private static final String SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<planDetailsResponse>"
            + "<responseCode>000</responseCode>"
            + "<planDetails>"
            + "<planId>1</planId>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<categoryType>Type</categoryType>"
            + "<categorySubType>Sub type</categorySubType>"
            + "<amountInRupees>500.0</amountInRupees>"
            + "<planDesc>Plan desc</planDesc>"
            + "<planAddnlInfo><paramTag>"
            + "<paramName> Plan duration</paramName><paramValue>10 days</paramValue>"
            + "</paramTag></planAddnlInfo>"
            + "<effectiveFrom>2021-12-27</effectiveFrom>"
            + "<effectiveTo>2022-12-27</effectiveTo>"
            + "<status>ACTIVE</status>"
            + "</planDetails>"
            + "<planDetails>"
            + "<planId>12</planId>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<categoryType>Type 2</categoryType>"
            + "<categorySubType>Sub type</categorySubType>"
            + "<amountInRupees>800.0</amountInRupees>"
            + "<planDesc>Plan desc 2</planDesc>"
            + "<planAddnlInfo><paramTag>"
            + "<paramName>Plan duration</paramName><paramValue>20 days</paramValue>"
            + "</paramTag></planAddnlInfo>"
            + "<effectiveFrom>2021-12-27</effectiveFrom>"
            + "<effectiveTo>2022-12-27</effectiveTo>"
            + "<status>DEACTIVATED</status>"
            + "</planDetails>"
            + "</planDetailsResponse>";

    /** Doc failure response sample (3476–3485) — has errorInfo → legacy throws. */
    private static final String FAILURE_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<planDetailsResponse>"
            + "<responseCode>200</responseCode>"
            + "<errorInfo><error>"
            + "<errorCode>P004</errorCode>"
            + "<errorMessage>No Data found!</errorMessage>"
            + "</error></errorInfo>"
            + "</planDetailsResponse>";

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private PlanPullService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setBaseUrl(BASE_URL);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        service = new PlanPullService(config, encryptionService,
                new RequestIdGenerator(), restTemplate);
    }

    private PlanPullRequest docRequest() {
        final PlanPullRequest request = new PlanPullRequest();
        request.setBillerId(List.of("DISH00000NAT01", "ZEE500000NAT01"));
        return request;
    }

    private void mockUpstream(final String responseBody) {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(responseBody));
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<HttpEntity<String>> bodyCaptor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }

    private String sentXml() {
        final ArgumentCaptor<HttpEntity<String>> captor = bodyCaptor();
        verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));
        return encryptionService.decrypt(captor.getValue().getBody(),
                config.getWorkingKey(), config.getIv());
    }

    // --- outbound wire ---------------------------------------------------------

    @Test
    void wire_urlQueryStringInOrder_textPlainRawBody() {
        mockUpstream(encryptionService.encrypt(SUCCESS_XML,
                config.getWorkingKey(), config.getIv()));

        service.getPlanDetails(docRequest());

        final ArgumentCaptor<HttpEntity<String>> captor = bodyCaptor();
        verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

        // capture the URL via the anyString() matcher position — re-verify with eq
        final ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), any(), eq(String.class));
        final String url = urlCaptor.getValue();

        // legacy lines 54–58: path + ?accessCode=..&requestId=..&ver=1.0&instituteId=..
        assertTrue(url.startsWith(BASE_URL + PATH + "?accessCode=" + config.getAccessCode()),
                url);
        assertTrue(url.contains("&requestId="), url);
        assertTrue(url.contains("&ver=1.0"), url);
        assertTrue(url.endsWith("&instituteId=" + config.getInstituteId()), url);
        // field order pinned: accessCode < requestId < ver < instituteId
        final int ac = url.indexOf("accessCode=");
        final int ri = url.indexOf("requestId=");
        final int ve = url.indexOf("ver=1.0");
        final int ii = url.indexOf("instituteId=");
        assertTrue(ac < ri && ri < ve && ve < ii, "query order wrong: " + url);

        // raw encrypted body, text/plain (legacy lines 62–65)
        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("text/plain", headers.getContentType().toString());
        assertNotNull(captor.getValue().getBody());
        assertTrue(!captor.getValue().getBody().contains("accessCode"),
                "body must be raw ciphertext, not a form");
    }

    @Test
    void request_docSampleShape_byteExact() {
        mockUpstream(encryptionService.encrypt(SUCCESS_XML,
                config.getWorkingKey(), config.getIv()));

        service.getPlanDetails(docRequest());

        assertEquals(DOC_REQ_BODY, sentXml());
    }

    // --- response parsing ------------------------------------------------------

    @Test
    void successResponse_docSample_parses_twoPlans() {
        mockUpstream(encryptionService.encrypt(SUCCESS_XML,
                config.getWorkingKey(), config.getIv()));

        final PlanPullResponse response = service.getPlanDetails(docRequest());

        assertEquals("000", response.getResponseCode());
        assertEquals(2, response.getPlanDetails().size());

        final PlanPullResponse.PlanDetail first = response.getPlanDetails().get(0);
        assertEquals("1", first.getPlanId());
        assertEquals("DISH00000NAT01", first.getBillerId());
        assertEquals("Type", first.getCategoryType());
        assertEquals("Sub type", first.getCategorySubType());
        assertEquals("500.0", first.getAmountInRupees());
        assertEquals("Plan desc", first.getPlanDesc());
        assertEquals("2021-12-27", first.getEffectiveFrom());
        assertEquals("2022-12-27", first.getEffectiveTo());
        assertEquals("ACTIVE", first.getStatus());
        assertEquals(" Plan duration",
                first.getPlanAddnlInfo().getParamTag().get(0).getParamName());
        assertEquals("10 days",
                first.getPlanAddnlInfo().getParamTag().get(0).getParamValue());

        final PlanPullResponse.PlanDetail second = response.getPlanDetails().get(1);
        assertEquals("12", second.getPlanId());
        assertEquals("DEACTIVATED", second.getStatus());
        assertNull(response.getErrorInfo());
    }

    // --- <ApiResponse> unwrap (legacy lines 75–83) -----------------------------

    @Test
    void wrappedSuccess_unwrapsDataThenDecrypts() {
        final String payload = encryptionService.encrypt(SUCCESS_XML,
                config.getWorkingKey(), config.getIv());
        mockUpstream("<ApiResponse><success>true</success>"
                + "<message>OK</message><data>" + payload + "</data></ApiResponse>");

        final PlanPullResponse response = service.getPlanDetails(docRequest());

        assertEquals("000", response.getResponseCode());
        assertEquals(2, response.getPlanDetails().size());
    }

    @Test
    void wrappedFailure_throwsApiErrorMessage() {
        mockUpstream("<ApiResponse><success>false</success>"
                + "<message>Invalid access code</message><data></data></ApiResponse>");

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        // legacy line 80 → wrapped by line 123
        assertEquals("Failed to fetch plan details: API error: Invalid access code",
                ex.getMessage());
    }

    // --- legacy <errorInfo> sniffing (lines 98–114) ----------------------------

    @Test
    void errorInfoResponse_throwsExtractedBillAvenueError() {
        mockUpstream(encryptionService.encrypt(FAILURE_XML,
                config.getWorkingKey(), config.getIv()));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        // legacy lines 103–111: FIRST errorCode/errorMessage by substring
        assertEquals("Failed to fetch plan details: "
                + "BillAvenue Error [P004]: No Data found!", ex.getMessage());
    }

    @Test
    void errorInfoWithoutCode_throwsGenericError() {
        mockUpstream(encryptionService.encrypt(
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<planDetailsResponse><responseCode>200</responseCode>"
                + "<errorInfo><error><errorMessage>oops</errorMessage></error></errorInfo>"
                + "</planDetailsResponse>",
                config.getWorkingKey(), config.getIv()));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        // legacy line 113 — no <errorCode> tag
        assertEquals("Failed to fetch plan details: "
                + "BillAvenue returned error response", ex.getMessage());
    }

    @Test
    void billerInfoResponseTag_alsoTriggersErrorPath_legacyBug() {
        // legacy line 98 checks <billerInfoResponse> (copy-paste bug) — a
        // response carrying that tag is treated as an error even though this
        // route never returns it. Replicated byte-compat.
        mockUpstream(encryptionService.encrypt(
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<billerInfoResponse><responseCode>000</responseCode>"
                + "</billerInfoResponse>",
                config.getWorkingKey(), config.getIv()));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        assertEquals("Failed to fetch plan details: "
                + "BillAvenue returned error response", ex.getMessage());
    }

    // --- legacy error behavior -------------------------------------------------

    @Test
    void nullBody_wrapsLegacyMessage_singleAttempt() {
        // legacy line 70: response.getBody().trim() NPEs — no null check
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok((String) null));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to fetch plan details: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void upstreamFailure_wrapsExactLegacyMessage_singleAttempt_noRetry() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error: connect timed out"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getPlanDetails(docRequest()));
        // legacy line 123 — single attempt
        assertEquals("Failed to fetch plan details: I/O error: connect timed out",
                ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void nullBillerIdList_npeBeforeTry_notWrapped() {
        // legacy line 38 logs .size() OUTSIDE the try → NPE is not wrapped
        final PlanPullRequest request = new PlanPullRequest();
        final NullPointerException ex = assertThrows(NullPointerException.class,
                () -> service.getPlanDetails(request));
        assertNotNull(ex.getMessage());
        verify(restTemplate, times(0)).postForEntity(anyString(), any(), eq(String.class));
    }
}
