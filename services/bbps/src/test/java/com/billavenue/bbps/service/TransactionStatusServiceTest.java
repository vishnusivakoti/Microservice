package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.TransactionStatusRequest;
import com.billavenue.bbps.dto.TransactionStatusResponse;
import com.billavenue.bbps.exception.BillAvenueException;

/**
 * Unit tests for {@link TransactionStatusService} — legacy behavior branches
 * with a mocked upstream (no network). Covers the outbound wire (form field
 * order, URL, request XML shape per doc 2444–2472), response parsing (doc
 * success sample 2539–2600 and invalid sample 2605–2615), the single-attempt
 * (no-retry) legacy behavior, and the exact legacy exception messages.
 */
@ExtendWith(MockitoExtension.class)
class TransactionStatusServiceTest {

    private static final String BASE_URL = "https://test.billavenue.com";
    private static final String EXPECTED_URL =
            BASE_URL + "/transactionStatus/fetchInfo/xml";

    /** Doc sample 1 (line 2446–2448): track by txn ref id, no dates. */
    private static final String DOC_SAMPLE_REQ_REF =
            "<transactionStatusReq><trackType>TRANS_REF_ID</trackType>"
            + "<trackValue>CC013194BAAE00044817</trackValue></transactionStatusReq>";

    /** Doc sample 2 (line 2460–2464): mobile + date range. */
    private static final String DOC_SAMPLE_REQ_MOBILE =
            "<transactionStatusReq><trackType>MOBILE_NO</trackType>"
            + "<trackValue>9876543210</trackValue>"
            + "<fromDate>2016-09-02</fromDate><toDate>2016-09-06</toDate>"
            + "</transactionStatusReq>";

    /** Doc success sample (2539–2600) — one txn, five input params. */
    private static final String SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<transactionStatusResp><responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason><txnList>"
            + "<agentId>CC01CC01513515340681</agentId><amount>100000</amount>"
            + "<billerId>OTME00005XXZ43</billerId>"
            + "<txnDate>2023-07-13T17:48:33+05:48</txnDate>"
            + "<txnReferenceId>CC013194BAAE00044817</txnReferenceId>"
            + "<txnStatus>SUCCESS</txnStatus><mobile>9898990084</mobile>"
            + "<approvalRefNumber>12345037</approvalRefNumber>"
            + "<inputParams><paramName>a</paramName><paramValue>10</paramValue></inputParams>"
            + "<inputParams><paramName>a b</paramName><paramValue>20</paramValue></inputParams>"
            + "<inputParams><paramName>a b c</paramName><paramValue>30</paramValue></inputParams>"
            + "<inputParams><paramName>a b c d</paramName><paramValue>40</paramValue></inputParams>"
            + "<inputParams><paramName>a b c d e</paramName><paramValue>50</paramValue></inputParams>"
            + "<txnRespType>FORWARD TYPE RESPONSE</txnRespType><custConvFee>0</custConvFee>"
            + "<respBillNumber>12303</respBillNumber><respBillPeriod>june</respBillPeriod>"
            + "<respCustomerName>BBPS</respCustomerName><respDueDate>2015-06-20</respDueDate>"
            + "</txnList></transactionStatusResp>";

    /** Doc invalid sample (2605–2615): unknown REQUEST_ID. */
    private static final String ERROR_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<transactionStatusResp><responseCode>205</responseCode>"
            + "<responseReason>FAILURE</responseReason><errorInfo><error>"
            + "<errorCode>V4008</errorCode>"
            + "<errorMessage>No Txn ID mapped against REQUEST_ID</errorMessage>"
            + "</error></errorInfo></transactionStatusResp>";

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private TransactionStatusService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setBaseUrl(BASE_URL);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        service = new TransactionStatusService(
                config, encryptionService, new RequestIdGenerator(), restTemplate);
    }

    private TransactionStatusRequest refRequest() {
        final TransactionStatusRequest request = new TransactionStatusRequest();
        request.setTrackType("TRANS_REF_ID");
        request.setTrackValue("CC013194BAAE00044817");
        return request;
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> formCaptor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }

    private void mockUpstream(final String plaintextResponse) {
        when(restTemplate.postForEntity(eq(EXPECTED_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(
                        encryptionService.encrypt(plaintextResponse,
                                config.getWorkingKey(), config.getIv())));
    }

    // --- outbound wire ---------------------------------------------------------

    @Test
    void outboundWire_formFieldsInOrder_urlHasNoQueryString() {
        mockUpstream(SUCCESS_XML);

        service.getTransactionStatus(refRequest());

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(EXPECTED_URL), captor.capture(), eq(String.class));

        final MultiValueMap<String, String> form = captor.getValue().getBody();
        assertNotNull(form);
        // legacy field order (TransactionStatusService lines 60–64)
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List.copyOf(form.keySet()));
        assertEquals(config.getAccessCode(), form.getFirst("accessCode"));
        assertEquals("1.0", form.getFirst("ver"));
        assertEquals(config.getInstituteId(), form.getFirst("instituteId"));

        final String requestId = form.getFirst("requestId");
        assertNotNull(requestId);
        assertEquals(35, requestId.length());

        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("application/x-www-form-urlencoded", headers.getContentType().toString());
        // pin: URL exactly base + endpoint, no '?' (legacy line 56)
        assertEquals(BASE_URL + "/transactionStatus/fetchInfo/xml", EXPECTED_URL);
        assertTrue(EXPECTED_URL.indexOf('?') < 0);
    }

    @Test
    void requestXml_docSampleShape_elementOrderAndNullOmission() {
        mockUpstream(SUCCESS_XML);

        service.getTransactionStatus(refRequest());

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(EXPECTED_URL), captor.capture(), eq(String.class));

        final String enc = captor.getValue().getBody().getFirst("encRequest");
        final String xml = encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
        // JAXB fragment = no XML declaration (legacy line 108); null
        // fromDate/toDate omitted — byte-identical to the doc sample body.
        assertEquals(DOC_SAMPLE_REQ_REF, xml);
    }

    @Test
    void requestXml_fromDateToDate_includedWhenPresent() {
        mockUpstream(SUCCESS_XML);

        final TransactionStatusRequest request = new TransactionStatusRequest();
        request.setTrackType("MOBILE_NO");
        request.setTrackValue("9876543210");
        request.setFromDate("2016-09-02");
        request.setToDate("2016-09-06");
        service.getTransactionStatus(request);

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(EXPECTED_URL), captor.capture(), eq(String.class));

        final String enc = captor.getValue().getBody().getFirst("encRequest");
        final String xml = encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
        assertEquals(DOC_SAMPLE_REQ_MOBILE, xml);
    }

    @Test
    void responseBody_isTrimmedBeforeDecrypt() {
        // upstream body with surrounding whitespace must still parse
        when(restTemplate.postForEntity(eq(EXPECTED_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("\n  "
                        + encryptionService.encrypt(SUCCESS_XML,
                                config.getWorkingKey(), config.getIv())
                        + "  \n"));

        final TransactionStatusResponse response =
                service.getTransactionStatus(refRequest());

        assertEquals("000", response.getResponseCode());
    }

    // --- response parsing ------------------------------------------------------

    @Test
    void successResponse_docSample_parsesAllFields() {
        mockUpstream(SUCCESS_XML);

        final TransactionStatusResponse response =
                service.getTransactionStatus(refRequest());

        assertEquals("000", response.getResponseCode());
        assertEquals("SUCCESS", response.getResponseReason());
        assertNull(response.getErrorInfo());
        assertNotNull(response.getTxnList());
        assertEquals(1, response.getTxnList().size());

        final TransactionStatusResponse.TxnInfo txn = response.getTxnList().get(0);
        assertEquals("CC01CC01513515340681", txn.getAgentId());
        assertEquals("100000", txn.getAmount());
        assertEquals("OTME00005XXZ43", txn.getBillerId());
        assertEquals("2023-07-13T17:48:33+05:48", txn.getTxnDate());
        assertEquals("CC013194BAAE00044817", txn.getTxnReferenceId());
        assertEquals("SUCCESS", txn.getTxnStatus());
        assertEquals("9898990084", txn.getMobile());
        assertEquals("12345037", txn.getApprovalRefNumber());
        assertEquals("FORWARD TYPE RESPONSE", txn.getTxnRespType());
        assertEquals("0", txn.getCustConvFee());
        assertEquals("12303", txn.getRespBillNumber());
        assertEquals("june", txn.getRespBillPeriod());
        assertEquals("BBPS", txn.getRespCustomerName());
        assertEquals("2015-06-20", txn.getRespDueDate());

        assertNotNull(txn.getInputParams());
        assertEquals(5, txn.getInputParams().size());
        assertEquals("a", txn.getInputParams().get(0).getParamName());
        assertEquals("10", txn.getInputParams().get(0).getParamValue());
        assertEquals("a b c d e", txn.getInputParams().get(4).getParamName());
        assertEquals("50", txn.getInputParams().get(4).getParamValue());
    }

    @Test
    void errorResponse_205V4008_parsesErrorInfo_txnListNull() {
        mockUpstream(ERROR_XML);

        final TransactionStatusResponse response =
                service.getTransactionStatus(refRequest());

        assertEquals("205", response.getResponseCode());
        assertEquals("FAILURE", response.getResponseReason());
        assertNull(response.getTxnList());
        assertNotNull(response.getErrorInfo());
        assertEquals(1, response.getErrorInfo().getError().size());
        assertEquals("V4008", response.getErrorInfo().getError().get(0).getErrorCode());
        assertEquals("No Txn ID mapped against REQUEST_ID",
                response.getErrorInfo().getError().get(0).getErrorMessage());
    }

    @Test
    void multipleTxnListElements_parseInOrder() {
        final String multi = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<transactionStatusResp><responseCode>000</responseCode>"
                + "<responseReason>SUCCESS</responseReason>"
                + "<txnList><agentId>A1</agentId><amount>100</amount>"
                + "<billerId>B1</billerId><txnDate>2026-01-01</txnDate>"
                + "<txnReferenceId>R1</txnReferenceId><txnStatus>SUCCESS</txnStatus>"
                + "<mobile>9876543210</mobile></txnList>"
                + "<txnList><agentId>A2</agentId><amount>200</amount>"
                + "<billerId>B2</billerId><txnDate>2026-01-02</txnDate>"
                + "<txnReferenceId>R2</txnReferenceId><txnStatus>FAILURE</txnStatus>"
                + "<mobile>9876543210</mobile></txnList>"
                + "</transactionStatusResp>";
        mockUpstream(multi);

        final TransactionStatusResponse response =
                service.getTransactionStatus(refRequest());

        assertEquals(2, response.getTxnList().size());
        assertEquals("R1", response.getTxnList().get(0).getTxnReferenceId());
        assertEquals("R2", response.getTxnList().get(1).getTxnReferenceId());
        assertEquals("FAILURE", response.getTxnList().get(1).getTxnStatus());
    }

    // --- legacy error behavior -------------------------------------------------

    @Test
    void emptyBody_wrapsExactLegacyMessage() {
        when(restTemplate.postForEntity(eq(EXPECTED_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(""));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getTransactionStatus(refRequest()));
        // legacy line 78 throws "Empty response received", then the single
        // catch (Exception) at legacy line 97 re-wraps it with the prefix
        assertEquals("Failed to fetch transaction status: Empty response received",
                ex.getMessage());
    }

    @Test
    void upstreamFailure_wrapsExactLegacyMessage_singleAttemptNoRetry() {
        when(restTemplate.postForEntity(eq(EXPECTED_URL), any(), eq(String.class)))
                .thenThrow(new ResourceAccessException("I/O error: connect timed out"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getTransactionStatus(refRequest()));
        // legacy line 99
        assertTrue(ex.getMessage().startsWith("Failed to fetch transaction status: "),
                "legacy message prefix expected but was: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("connect timed out"));
        // legacy has NO access-denied retry loop on this route (gap reported)
        verify(restTemplate, times(1)).postForEntity(eq(EXPECTED_URL), any(), eq(String.class));
    }

    @Test
    void accessDeniedHtmlBody_failsLikeLegacy_noRetry() {
        // legacy decrypts the raw body directly — an HTML page is not hex, so
        // it fails exactly like legacy (no <ApiResponse> unwrap on this route)
        when(restTemplate.postForEntity(eq(EXPECTED_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(
                        "<!DOCTYPE html><html><body>Unauthorized Access Detected</body></html>"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getTransactionStatus(refRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to fetch transaction status: "),
                "legacy message prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(EXPECTED_URL), any(), eq(String.class));
    }
}
