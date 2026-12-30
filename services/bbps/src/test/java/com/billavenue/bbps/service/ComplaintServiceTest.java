package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.ComplaintRegistrationRequest;
import com.billavenue.bbps.dto.ComplaintRegistrationResponse;
import com.billavenue.bbps.dto.ComplaintTrackingRequest;
import com.billavenue.bbps.dto.ComplaintTrackingResponse;
import com.billavenue.bbps.entity.Complaint;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.ComplaintRepository;

/**
 * Unit tests for {@link ComplaintService} — legacy behavior branches with a
 * mocked upstream (no network, no DB, no SMS). Covers the outbound wire
 * (form field order, <b>ver=2.0</b>, URLs per doc 2704/2890), the doc-sample
 * request/response shapes (2720–2913), the legacy "frontend fields ARE
 * marshalled" quirk, the save+SMS gating (legacy lines 84–87), and the exact
 * legacy exception messages (lines 93/144).
 */
@ExtendWith(MockitoExtension.class)
class ComplaintServiceTest {

    private static final String BASE_URL = "https://test.billavenue.com";
    private static final String REGISTER_URL = BASE_URL + "/extComplaints/register/xml";
    private static final String TRACK_URL = BASE_URL + "/extComplaints/track/xml";

    /** Doc register request sample (2722–2726) — body, declaration stripped. */
    private static final String DOC_REGISTER_REQ_BODY =
            "<complaintRegistrationReq>"
            + "<txnRefId>CC015135BAAA92192259</txnRefId>"
            + "<complaintDesc>Complaint initiated through API</complaintDesc>"
            + "<complaintDisposition>Bill Paid but Amount not adjusted or still showing due amount "
            + "</complaintDisposition></complaintRegistrationReq>";

    /** Doc register response sample (2836–2842). */
    private static final String REGISTER_SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<complaintRegistrationResp>"
            + "<complaintAssigned>OU12</complaintAssigned>"
            + "<complaintId>CC01FDB0334EB11</complaintId>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason>"
            + "<transactionDetails/>"
            + "</complaintRegistrationResp>";

    /** Doc track request sample (2901–2903). */
    private static final String DOC_TRACK_REQ_BODY =
            "<complaintTrackingReq><complaintId>CC01FDB0334EB11</complaintId>"
            + "</complaintTrackingReq>";

    /** Doc track response sample (2907–2913). */
    private static final String TRACK_SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<complaintTrackingResp>"
            + "<complaintId>CC01FDB0334EB11</complaintId>"
            + "<complaintRemarks>NA</complaintRemarks>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason>"
            + "<complaintStatus>ASSIGNED</complaintStatus>"
            + "</complaintTrackingResp>";

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private SmsService smsService;

    @Mock
    private ComplaintRepository complaintRepository;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private ComplaintService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setBaseUrl(BASE_URL);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        service = new ComplaintService(config, encryptionService,
                new RequestIdGenerator(), restTemplate, smsService, complaintRepository);
    }

    private ComplaintRegistrationRequest registerRequest() {
        final ComplaintRegistrationRequest request = new ComplaintRegistrationRequest();
        request.setTxnRefId("CC015135BAAA92192259");
        request.setComplaintDesc("Complaint initiated through API");
        request.setComplaintDisposition(
                "Bill Paid but Amount not adjusted or still showing due amount ");
        return request;
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> formCaptor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }

    private void mockUpstream(final String url, final String plaintextResponse) {
        when(restTemplate.postForEntity(eq(url), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(plaintextResponse,
                        config.getWorkingKey(), config.getIv())));
    }

    private String sentXml(final String url) {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(url), captor.capture(), eq(String.class));
        final String enc = captor.getValue().getBody().getFirst("encRequest");
        return encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
    }

    // --- outbound wire ---------------------------------------------------------

    @Test
    void registerWire_formFieldsInOrder_ver2_urlNoQueryString() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        service.registerComplaint(registerRequest());

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(REGISTER_URL), captor.capture(), eq(String.class));

        final MultiValueMap<String, String> form = captor.getValue().getBody();
        assertNotNull(form);
        assertEquals(java.util.List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List_of(form));
        assertEquals(config.getAccessCode(), form.getFirst("accessCode"));
        // doc 2710–2712: complaints use ver=2.0 (NPCI complaint APIs)
        assertEquals("2.0", form.getFirst("ver"));
        assertEquals(config.getInstituteId(), form.getFirst("instituteId"));
        assertEquals(35, form.getFirst("requestId").length());

        final HttpHeaders headers = captor.getValue().getHeaders();
        assertEquals("application/x-www-form-urlencoded", headers.getContentType().toString());
        assertEquals(REGISTER_URL, config.getBaseUrl() + "/extComplaints/register/xml");
        assertTrue(REGISTER_URL.indexOf('?') < 0);
    }

    @Test
    void trackWire_formFieldsInOrder_ver2() {
        mockUpstream(TRACK_URL, TRACK_SUCCESS_XML);

        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");
        service.trackComplaint(request);

        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor = formCaptor();
        verify(restTemplate).postForEntity(eq(TRACK_URL), captor.capture(), eq(String.class));

        final MultiValueMap<String, String> form = captor.getValue().getBody();
        assertEquals(java.util.List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                List_of(form));
        assertEquals("2.0", form.getFirst("ver"));
        assertEquals(TRACK_URL, config.getBaseUrl() + "/extComplaints/track/xml");
    }

    private static java.util.List<String> List_of(final MultiValueMap<String, String> form) {
        return java.util.List.copyOf(form.keySet());
    }

    // --- request XML -----------------------------------------------------------

    @Test
    void registerRequest_docSampleShape_byteExact() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        service.registerComplaint(registerRequest());

        // JAXB fragment = no XML declaration; null fields omitted — body is
        // byte-identical to the doc sample (2722–2726, incl. trailing space).
        assertEquals(DOC_REGISTER_REQ_BODY, sentXml(REGISTER_URL));
    }

    @Test
    void registerRequest_frontendFields_areMarshalled_legacyQuirk() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        final ComplaintRegistrationRequest request = registerRequest();
        request.setComplaintType("Transaction");
        request.setParticipationType("BILLER");
        request.setAgentId("CC01CC01513515340681");
        request.setBillerId("OTME00005XXZ43");
        request.setServReason("Reason");
        request.setCustomerMobile("9876543210");
        request.setFromDate("2026-09-02");
        request.setToDate("2026-09-06");
        service.registerComplaint(request);

        final String xml = sentXml(REGISTER_URL);
        // legacy comment claims these are NOT sent — with FIELD access they
        // are; replicated byte-compat (documented in the DTO)
        assertTrue(xml.contains("<customerMobile>9876543210</customerMobile>"),
                "customerMobile must be on the wire: " + xml);
        assertTrue(xml.contains("<fromDate>2026-09-02</fromDate>"), xml);
        assertTrue(xml.contains("<toDate>2026-09-06</toDate>"), xml);
        // declaration order = doc element-table order
        assertTrue(xml.indexOf("<complaintType>") < xml.indexOf("<txnRefId>"), xml);
        assertTrue(xml.indexOf("<txnRefId>") < xml.indexOf("<billerId>"), xml);
        assertTrue(xml.indexOf("<billerId>") < xml.indexOf("<complaintDesc>"), xml);
        assertTrue(xml.indexOf("<complaintDesc>") < xml.indexOf("<servReason>"), xml);
        assertTrue(xml.indexOf("<servReason>") < xml.indexOf("<complaintDisposition>"), xml);
        assertTrue(xml.indexOf("<complaintDisposition>") < xml.indexOf("<customerMobile>"), xml);
    }

    @Test
    void trackRequest_docSampleShape_byteExact() {
        mockUpstream(TRACK_URL, TRACK_SUCCESS_XML);

        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");
        service.trackComplaint(request);

        assertEquals(DOC_TRACK_REQ_BODY, sentXml(TRACK_URL));
    }

    @Test
    void register_offListDisposition_passesThrough_noLocalValidation() {
        // Byte-compat guard: the V6 disposition table must NEVER be used to
        // validate register requests. Legacy accepted any string and the CU
        // enforces the list upstream (doc 3016–3043; live proof: off-list
        // value → 205 + "V5005 Incorrect disposition description").
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        final ComplaintRegistrationRequest request = registerRequest();
        request.setComplaintDisposition("Amount deducted multiple times"); // not in doc table
        service.registerComplaint(request);

        final String xml = sentXml(REGISTER_URL);
        assertTrue(xml.contains(
                        "<complaintDisposition>Amount deducted multiple times"
                                + "</complaintDisposition>"),
                "off-list disposition must still go on the wire verbatim: " + xml);
        verify(complaintRepository).save(any(Complaint.class));
    }

    // --- response parsing ------------------------------------------------------

    @Test
    void registerResponse_docSample_parses_transactionDetailsDropped() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        final ComplaintRegistrationResponse response =
                service.registerComplaint(registerRequest());

        // doc sample carries <transactionDetails/> — the legacy DTO has no
        // such field, JAXB drops it (legacy gap, reported)
        assertEquals("OU12", response.getComplaintAssigned());
        assertEquals("CC01FDB0334EB11", response.getComplaintId());
        assertEquals("000", response.getResponseCode());
        assertEquals("SUCCESS", response.getResponseReason());
        assertNull(response.getErrorInfo());
    }

    @Test
    void registerErrorResponse_parses() {
        mockUpstream(REGISTER_URL,
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<complaintRegistrationResp>"
                + "<responseCode>201</responseCode>"
                + "<responseReason>FAILURE</responseReason>"
                + "<errorInfo><error><errorCode>V4003</errorCode>"
                + "<errorMessage>Invalid TRANS_REF_ID</errorMessage></error></errorInfo>"
                + "</complaintRegistrationResp>");

        final ComplaintRegistrationResponse response =
                service.registerComplaint(registerRequest());

        assertEquals("201", response.getResponseCode());
        assertNull(response.getComplaintId());
        assertNotNull(response.getErrorInfo());
        assertEquals("V4003", response.getErrorInfo().getError().get(0).getErrorCode());
        assertEquals("Invalid TRANS_REF_ID",
                response.getErrorInfo().getError().get(0).getErrorMessage());
    }

    @Test
    void trackResponse_docSample_parses() {
        mockUpstream(TRACK_URL, TRACK_SUCCESS_XML);

        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");
        final ComplaintTrackingResponse response = service.trackComplaint(request);

        assertEquals("CC01FDB0334EB11", response.getComplaintId());
        assertEquals("NA", response.getComplaintRemarks());
        assertEquals("000", response.getResponseCode());
        assertEquals("SUCCESS", response.getResponseReason());
        assertEquals("ASSIGNED", response.getComplaintStatus());
        assertNull(response.getErrorInfo());
        assertNull(response.getComplaintAssigned());
    }

    // --- save + SMS gating (legacy lines 84–87 / 183 / 191–209) ----------------

    @Test
    void register_saveThenSms_whenComplaintIdAndMobile() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        final ComplaintRegistrationRequest request = registerRequest();
        request.setCustomerMobile("9876543210");
        request.setComplaintType("Transaction");
        service.registerComplaint(request);

        final ArgumentCaptor<Complaint> captor = ArgumentCaptor.forClass(Complaint.class);
        verify(complaintRepository).save(captor.capture());
        final Complaint saved = captor.getValue();
        assertEquals("CC01FDB0334EB11", saved.getComplaintId());
        assertEquals("Transaction", saved.getComplaintType());
        assertEquals("CC015135BAAA92192259", saved.getTxnRefId());
        assertEquals("Complaint initiated through API", saved.getComplaintDesc());
        assertEquals("9876543210", saved.getCustomerMobile());
        assertEquals(Complaint.ComplaintStatus.PENDING, saved.getStatus());

        verify(smsService).sendComplaintRegistrationSms(
                "9876543210", "CC015135BAAA92192259", "CC01FDB0334EB11");

        // legacy order: save first, then SMS (lines 85–86)
        final InOrder order = inOrder(complaintRepository, smsService);
        order.verify(complaintRepository).save(any(Complaint.class));
        order.verify(smsService).sendComplaintRegistrationSms(anyString(), anyString(), anyString());
    }

    @Test
    void register_saveWithoutSms_whenNoMobile() {
        mockUpstream(REGISTER_URL, REGISTER_SUCCESS_XML);

        service.registerComplaint(registerRequest()); // no customerMobile

        verify(complaintRepository).save(any(Complaint.class));
        verify(smsService, never()).sendComplaintRegistrationSms(anyString(), anyString(), anyString());
    }

    @Test
    void register_noSaveNoSms_whenComplaintIdMissing() {
        mockUpstream(REGISTER_URL,
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<complaintRegistrationResp>"
                + "<responseCode>201</responseCode><responseReason>FAILURE</responseReason>"
                + "</complaintRegistrationResp>");

        final ComplaintRegistrationRequest request = registerRequest();
        request.setCustomerMobile("9876543210");
        service.registerComplaint(request);

        // legacy gate: save+SMS only when a complaint id came back (line 84)
        verify(complaintRepository, never()).save(any(Complaint.class));
        verify(smsService, never()).sendComplaintRegistrationSms(anyString(), anyString(), anyString());
    }

    @Test
    void register_saveFailureSwallowed_responseReturned() {
        when(restTemplate.postForEntity(eq(REGISTER_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(REGISTER_SUCCESS_XML,
                        config.getWorkingKey(), config.getIv())));
        when(complaintRepository.save(any(Complaint.class)))
                .thenThrow(new RuntimeException("db down"));

        final ComplaintRegistrationResponse response =
                service.registerComplaint(registerRequest());
        assertEquals("CC01FDB0334EB11", response.getComplaintId());
    }

    @Test
    void register_smsFailureSwallowed_responseReturned() {
        when(restTemplate.postForEntity(eq(REGISTER_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(encryptionService.encrypt(REGISTER_SUCCESS_XML,
                        config.getWorkingKey(), config.getIv())));
        org.mockito.Mockito.doThrow(new RuntimeException("sms down"))
                .when(smsService).sendComplaintRegistrationSms(anyString(), anyString(), anyString());

        final ComplaintRegistrationRequest request = registerRequest();
        request.setCustomerMobile("9876543210");
        final ComplaintRegistrationResponse response = service.registerComplaint(request);
        assertEquals("CC01FDB0334EB11", response.getComplaintId());
    }

    @Test
    void track_neverSavesOrTexts() {
        mockUpstream(TRACK_URL, TRACK_SUCCESS_XML);

        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");
        service.trackComplaint(request);

        verify(complaintRepository, never()).save(any(Complaint.class));
        verify(smsService, never()).sendComplaintRegistrationSms(anyString(), anyString(), anyString());
    }

    // --- legacy error behavior -------------------------------------------------

    @Test
    void register_upstreamFailure_wrapsExactLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(eq(REGISTER_URL), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error: connect timed out"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.registerComplaint(registerRequest()));
        // legacy line 93
        assertTrue(ex.getMessage().startsWith("Failed to register complaint: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(REGISTER_URL), any(), eq(String.class));
    }

    @Test
    void register_nullBody_wrapsLegacyMessage_noEmptyCheck() {
        // legacy has NO empty-body check on this route: body.trim() NPEs and
        // the single catch wraps it (unlike txn-status's explicit message)
        when(restTemplate.postForEntity(eq(REGISTER_URL), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok((String) null));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.registerComplaint(registerRequest()));
        assertTrue(ex.getMessage().startsWith("Failed to register complaint: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(REGISTER_URL), any(), eq(String.class));
    }

    @Test
    void track_upstreamFailure_wrapsExactLegacyMessage_singleAttempt() {
        when(restTemplate.postForEntity(eq(TRACK_URL), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException(
                        "I/O error: connect timed out"));

        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");
        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.trackComplaint(request));
        // legacy line 144
        assertTrue(ex.getMessage().startsWith("Failed to track complaint: "),
                "legacy prefix expected but was: " + ex.getMessage());
        verify(restTemplate, times(1)).postForEntity(eq(TRACK_URL), any(), eq(String.class));
    }
}
