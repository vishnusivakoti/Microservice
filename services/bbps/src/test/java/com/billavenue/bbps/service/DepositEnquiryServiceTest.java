package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.DepositEnquiryRequest;
import com.billavenue.bbps.dto.DepositEnquiryResponse;
import com.billavenue.bbps.exception.BillAvenueException;

/**
 * Unit tests for {@link DepositEnquiryService} — doc-only route (no legacy),
 * so the pins are: the {@code /billpay/} family wire (form fields in order,
 * ver=1.0, URL with NO query string), the doc request sample byte-exact
 * (3776–3786), the doc success/failure response parsing (3863–3905) and the
 * exact error-message prefixes. Doc BBPS v2.8.5 3766–3926.
 */
@ExtendWith(MockitoExtension.class)
class DepositEnquiryServiceTest {

    private static final String BASE_URL = "https://test.billavenue.com";
    private static final String DEPOSIT_URL = BASE_URL + "/enquireDeposit/fetchDetails/xml";

    /** Doc request sample (3777–3786), declaration stripped. */
    private static final String DOC_REQ_BODY =
            "<depositDetailsRequest>"
            + "<fromDate>2017-07-10</fromDate>"
            + "<toDate>2017-07-15</toDate>"
            + "<transType>DR</transType>"
            + "<agents>"
            + "<agentId>OU21AB11AGT000008032</agentId>"
            + "<agentId>OU21AB11AGT000008034</agentId>"
            + "<agentId>OU21AB11AGT000008036</agentId>"
            + "</agents>"
            + "</depositDetailsRequest>";

    /** Doc success response sample (3863–3887). */
    private static final String SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<DepositEnquiryResponse>"
            + "<responseCode>000</responseCode>"
            + "<instituteId>OU21</instituteId>"
            + "<currentBalance>252000.00</currentBalance>"
            + "<currency>INR</currency>"
            + "<transaction>"
            + "<entry>"
            + "<agentId>OU21AB11AGT000008032</agentId>"
            + "<transactionId>OU212K110400</transactionId>"
            + "<requestId>REF001TRANS0001DT11042017SR00012001</requestId>"
            + "<amount>1160.00</amount>"
            + "<transType>DR</transType>"
            + "<datetime>2017-04-12 12:35:30</datetime>"
            + "</entry>"
            + "<entry>"
            + "<agentId>OU21AB11AGT000008034</agentId>"
            + "<transactionId>OU212K557801</transactionId>"
            + "<requestId>REF001TRANS0001DT11042017SR00095421</requestId>"
            + "<amount>1000.00</amount>"
            + "<transType>DR</transType>"
            + "<datetime>2017-04-11 12:35:30</datetime>"
            + "</entry>"
            + "</transaction>"
            + "</DepositEnquiryResponse>";

    /**
     * Doc failure sample (3896–3905) with the tag case corrected: the doc
     * opens {@code <ErrorMessage>} and closes {@code </errorMessage>}
     * (literal unparseable XML — gap reported); every other BillAvenue error
     * block uses lowercase {@code errorMessage}.
     */
    private static final String FAILURE_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<DepositEnquiryResponse>"
            + "<responseCode>200</responseCode>"
            + "<errorInfo><error>"
            + "<errorCode>AE001</errorCode>"
            + "<errorMessage>Processing error - Invalid Data. </errorMessage>"
            + "</error></errorInfo>"
            + "</DepositEnquiryResponse>";

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private DepositEnquiryService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setBaseUrl(BASE_URL);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        service = new DepositEnquiryService(config, encryptionService,
                new RequestIdGenerator(), restTemplate);
    }

    private DepositEnquiryRequest docRequest() {
        final DepositEnquiryRequest request = new DepositEnquiryRequest();
        request.setFromDate("2017-07-10");
        request.setToDate("2017-07-15");
        request.setTransType("DR");
        request.setAgents(List.of(
                "OU21AB11AGT000008032",
                "OU21AB11AGT000008034",
                "OU21AB11AGT000008036"));
        return request;
    }

    private void mockUpstream(final String plaintextResponse) {
        when(restTemplate.postForEntity(eq(DEPOSIT_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(plaintextResponse,
                        config.getWorkingKey(), config.getIv())));
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> formCaptor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }

    private String sentXml() {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(DEPOSIT_URL), captor.capture(), eq(String.class));
        final String enc = captor.getValue().getBody().getFirst("encRequest");
        return encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
    }

    // --- outbound wire ---------------------------------------------------------

    @Test
    void wire_formFieldsInOrder_ver1_urlNoQueryString() {
        mockUpstream(SUCCESS_XML);

        service.fetchDepositDetails(docRequest());

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(DEPOSIT_URL), captor.capture(), eq(String.class));

        final MultiValueMap<String, String> form = captor.getValue().getBody();
        assertNotNull(form);
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List.copyOf(form.keySet()));
        assertEquals(config.getAccessCode(), form.getFirst("accessCode"));
        // billpay family (bill-payment/bill-validation) uses ver=1.0
        assertEquals("1.0", form.getFirst("ver"));
        assertEquals(config.getInstituteId(), form.getFirst("instituteId"));
        assertEquals(35, form.getFirst("requestId").length());

        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("application/x-www-form-urlencoded", headers.getContentType().toString());
        // doc 3773: /billpay/enquireDeposit/fetchDetails/xml — no query string
        assertEquals(DEPOSIT_URL,
                config.getBaseUrl() + "/enquireDeposit/fetchDetails/xml");
        assertTrue(DEPOSIT_URL.indexOf('?') < 0);
    }

    @Test
    void request_docSampleShape_byteExact() {
        mockUpstream(SUCCESS_XML);

        service.fetchDepositDetails(docRequest());

        assertEquals(DOC_REQ_BODY, sentXml());
    }

    @Test
    void request_transactionIdAndRequestId_marshalledFirst_whenPresent() {
        mockUpstream(SUCCESS_XML);

        final DepositEnquiryRequest request = new DepositEnquiryRequest();
        request.setTransactionId("CC014263BAAA67235101");
        request.setRequestId("BLVL5W2D8TB7QC11525099CVQ7RQWU0UOAK");
        request.setFromDate("2017-07-10");
        request.setToDate("2017-07-15");
        service.fetchDepositDetails(request);

        final String xml = sentXml();
        assertTrue(xml.startsWith("<depositDetailsRequest>"
                + "<transactionId>CC014263BAAA67235101</transactionId>"
                + "<requestId>BLVL5W2D8TB7QC11525099CVQ7RQWU0UOAK</requestId>"
                + "<fromDate>2017-07-10</fromDate>"), xml);
        // agents omitted entirely when null (doc: 0 or more)
        assertTrue(!xml.contains("<agents"), xml);
    }

    // --- response parsing ------------------------------------------------------

    @Test
    void successResponse_docSample_parses_twoEntries() {
        mockUpstream(SUCCESS_XML);

        final DepositEnquiryResponse response = service.fetchDepositDetails(docRequest());

        assertEquals("000", response.getResponseCode());
        assertEquals("OU21", response.getInstituteId());
        // scale preserved — String field, not a number
        assertEquals("252000.00", response.getCurrentBalance());
        assertEquals("INR", response.getCurrency());
        assertEquals(2, response.getTransaction().size());

        final DepositEnquiryResponse.Entry first = response.getTransaction().get(0);
        assertEquals("OU21AB11AGT000008032", first.getAgentId());
        assertEquals("OU212K110400", first.getTransactionId());
        assertEquals("REF001TRANS0001DT11042017SR00012001", first.getRequestId());
        assertEquals("1160.00", first.getAmount());
        assertEquals("DR", first.getTransType());
        assertEquals("2017-04-12 12:35:30", first.getDatetime());

        assertEquals("OU212K557801", response.getTransaction().get(1).getTransactionId());
        assertEquals("1000.00", response.getTransaction().get(1).getAmount());
        assertEquals(null, response.getErrorInfo());
    }

    @Test
    void failureResponse_docSample_parses_ae001() {
        mockUpstream(FAILURE_XML);

        final DepositEnquiryResponse response = service.fetchDepositDetails(docRequest());

        assertEquals("200", response.getResponseCode());
        assertEquals(null, response.getInstituteId());
        assertEquals(null, response.getTransaction());
        assertNotNull(response.getErrorInfo());
        assertEquals(1, response.getErrorInfo().getError().size());
        assertEquals("AE001", response.getErrorInfo().getError().get(0).getErrorCode());
        // doc 3902 keeps the trailing space — verbatim
        assertEquals("Processing error - Invalid Data. ",
                response.getErrorInfo().getError().get(0).getErrorMessage());
    }

    // --- legacy-family error behavior ------------------------------------------

    @Test
    void emptyBody_wrapsExactMessage_singleAttempt() {
        when(restTemplate.postForEntity(eq(DEPOSIT_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(""));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchDepositDetails(docRequest()));
        assertEquals("Failed to fetch deposit details: Empty response received",
                ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(DEPOSIT_URL), any(), eq(String.class));
    }

    @Test
    void nullBody_wrapsPrefix_singleAttempt() {
        when(restTemplate.postForEntity(eq(DEPOSIT_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok((String) null));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchDepositDetails(docRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to fetch deposit details: "),
                "prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(DEPOSIT_URL), any(), eq(String.class));
    }

    @Test
    void upstreamFailure_wrapsExactMessage_singleAttempt_noRetry() {
        when(restTemplate.postForEntity(eq(DEPOSIT_URL), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error: connect timed out"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchDepositDetails(docRequest()));
        assertEquals("Failed to fetch deposit details: I/O error: connect timed out",
                ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(DEPOSIT_URL), any(), eq(String.class));
    }

    @Test
    void directDecrypt_noApiResponseUnwrap() {
        // billpay family style — an XML/HTML body fails exactly like legacy
        // bill-payment would (decrypt of non-ciphertext throws → wrapped)
        when(restTemplate.postForEntity(eq(DEPOSIT_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("<html><body>Service unavailable</body></html>"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchDepositDetails(docRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to fetch deposit details: "),
                ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(DEPOSIT_URL), any(), eq(String.class));
    }

    @Test
    void emptyAgentList_stillMarshalsWrapper() {
        mockUpstream(SUCCESS_XML);

        final DepositEnquiryRequest request = docRequest();
        request.setAgents(List.of());
        service.fetchDepositDetails(request);

        // doc 3801: "0 or more Agents" — an empty list still emits the wrapper
        assertEquals("<depositDetailsRequest>"
                + "<fromDate>2017-07-10</fromDate>"
                + "<toDate>2017-07-15</toDate>"
                + "<transType>DR</transType>"
                + "<agents/>"
                + "</depositDetailsRequest>", sentXml());
    }
}
