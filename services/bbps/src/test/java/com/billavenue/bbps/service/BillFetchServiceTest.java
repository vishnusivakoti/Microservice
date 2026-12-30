package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillFetchRequest;
import com.billavenue.bbps.dto.BillFetchResponse;
import com.billavenue.bbps.entity.BillFetch;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.exception.BillFetchNotSupportedException;
import com.billavenue.bbps.repository.BillFetchRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link BillFetchService} — legacy behavior branches with a
 * mocked upstream (no network, no DB). Exact legacy message strings, the
 * captured legacy outbound XML (byte pins) and the three document-driven
 * fixes F1–F3 are asserted here.
 */
@ExtendWith(MockitoExtension.class)
class BillFetchServiceTest {

    private static final String AGENT_ID = "CC01CC01513515340681";
    private static final String BILLER_ID = "DELECTRICITY01";

    /** Captured legacy outbound XML fixtures (docker logs of the live service). */
    private static final String REQ_MINIMAL = "legacy-fetch-req-minimal.xml";
    private static final String REQ_FRONTEND = "legacy-fetch-req-frontend.xml";
    private static final String REQ_MOB = "legacy-fetch-req-mob.xml";

    /** Synthetic success response built from the document's sample (p26-27). */
    private static final String SUCCESS_XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" "
            + "standalone=\"yes\"?><billFetchResponse><responseCode>000</responseCode>"
            + "<inputParams><input><paramName>MOBILE NUMBER</paramName>"
            + "<paramValue>8004480444</paramValue></input></inputParams>"
            + "<billerResponse><amountOptions><option><amountName>Plan 1 Amount</amountName>"
            + "<amountValue>900</amountValue></option><option><amountName>Plan 2 Amount"
            + "</amountName><amountValue>4900</amountValue></option></amountOptions>"
            + "<billAmount>900</billAmount><billNumber>INV-001</billNumber>"
            + "<billDate>01-12-2026</billDate><billPeriod>Dec-2026</billPeriod>"
            + "<customerName>Test Customer</customerName><dueDate>15-12-2026</dueDate>"
            + "</billerResponse><additionalInfo><info><infoName>Plan 3 Summary</infoName>"
            + "<infoValue>Plan id: 303</infoValue></info></additionalInfo>"
            + "</billFetchResponse>";

    private static final String ACCESS_DENIED_HTML =
            "<!DOCTYPE html><html><body>Unauthorized Access Detected</body></html>";

    @Mock
    private BillerInfoRepository billerInfoRepository;

    @Mock
    private BillFetchRepository billFetchRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private BillFetchService service;

    private static String fixture(final String name) {
        try (InputStream in = BillFetchServiceTest.class
                .getResourceAsStream("/compat/" + name)) {
            if (in == null) {
                throw new IllegalStateException("fixture missing: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("fixture unreadable: " + name, e);
        }
    }

    /**
     * Request-XML pins were extracted with {@code grep} from the legacy log,
     * which appends a line terminator the wire never had — strip it so the
     * comparison is on the exact marshalled bytes.
     */
    private static String requestPin(final String name) {
        return fixture(name).replaceAll("[\\r\\n]+$", "");
    }

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setAgentId(AGENT_ID);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        config.setBaseUrl("http://localhost:9");
        config.setDefaultDeviceIp("192.168.2.183");
        config.setDefaultDeviceMac("01-23-45-67-89-ab");
        service = new BillFetchService(config, encryptionService, new RequestIdGenerator(),
                restTemplate, billerInfoRepository, billFetchRepository, userRepository,
                new ObjectMapper());
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private String enc(final String xml) {
        return encryptionService.encrypt(xml, config.getWorkingKey(), config.getIv());
    }

    private void upstreamReturns(final String body) {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(body));
    }

    /** Minimal probe-A-shaped request (no agentId, no agentDeviceInfo). */
    private BillFetchRequest minimalRequest() {
        BillFetchRequest request = new BillFetchRequest();
        request.setBillerId(BILLER_ID);
        BillFetchRequest.CustomerInfo customerInfo = new BillFetchRequest.CustomerInfo();
        customerInfo.setCustomerMobile("9892506507");
        request.setCustomerInfo(customerInfo);
        request.setInputParams(inputParams("CustomerId", "12345"));
        return request;
    }

    private BillFetchRequest.InputParams inputParams(final String name, final String value) {
        BillFetchRequest.InputParams inputParams = new BillFetchRequest.InputParams();
        BillFetchRequest.Input input = new BillFetchRequest.Input();
        input.setParamName(name);
        input.setParamValue(value);
        inputParams.setInput(List.of(input));
        return inputParams;
    }

    @SuppressWarnings("unchecked")
    private HttpEntity<MultiValueMap<String, String>> capturedEntity() {
        ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));
        return captor.getValue();
    }

    private String capturedRequestXml() {
        String enc = capturedEntity().getBody().getFirst("encRequest");
        return encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
    }

    // --- Outbound XML byte pins (captured from the live legacy service) -----

    @Test
    void requestXml_minimal_isByteIdenticalToCapturedLegacy() throws Exception {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));

        service.fetchBill(minimalRequest());

        assertEquals(requestPin(REQ_MINIMAL), capturedRequestXml(),
                "minimal request XML must be byte-identical to legacy output");
    }

    @Test
    void requestXml_frontendShaped_isByteIdenticalToCapturedLegacy() throws Exception {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));

        BillFetchRequest request = new BillFetchRequest();
        request.setAgentId(AGENT_ID);
        BillFetchRequest.AgentDeviceInfo device = new BillFetchRequest.AgentDeviceInfo();
        device.setIp("192.168.2.73");
        device.setInitChannel("AGT");
        device.setMac("01-23-45-67-89-ab");
        request.setAgentDeviceInfo(device);
        BillFetchRequest.CustomerInfo customer = new BillFetchRequest.CustomerInfo();
        customer.setCustomerMobile("9892506507");
        customer.setCustomerEmail("test@example.com");
        customer.setCustomerAdhaar("");
        customer.setCustomerPan("");
        request.setCustomerInfo(customer);
        request.setBillerId(BILLER_ID);
        request.setInputParams(inputParams("CustomerId", "12345"));

        service.fetchBill(request);

        assertEquals(requestPin(REQ_FRONTEND), capturedRequestXml(),
                "frontend-shaped request XML must be byte-identical to legacy output");
    }

    // --- F1: initChannel handling (document element table) -------------------

    @Test
    void requestXml_clientMobChannel_isHonored_documentFixOverLegacyForcedAgt()
            throws Exception {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));

        BillFetchRequest request = new BillFetchRequest();
        request.setAgentId(AGENT_ID);
        BillFetchRequest.AgentDeviceInfo device = new BillFetchRequest.AgentDeviceInfo();
        device.setIp("103.108.7.127");
        device.setInitChannel("MOB");
        device.setMac("01-23-45-67-89-ab");
        device.setImei("000000000000000");
        device.setOs("android");
        device.setApp("tripozo");
        request.setAgentDeviceInfo(device);
        BillFetchRequest.CustomerInfo customer = new BillFetchRequest.CustomerInfo();
        customer.setCustomerMobile("8004480444");
        request.setCustomerInfo(customer);
        request.setBillerId(BILLER_ID);
        request.setInputParams(inputParams("CustomerId", "12345"));

        service.fetchBill(request);

        String xml = capturedRequestXml();
        assertTrue(xml.contains("<initChannel>MOB</initChannel>"),
                "document-valid MOB channel must be preserved (legacy forced AGT): " + xml);
        assertTrue(xml.contains("<imei>000000000000000</imei>"));
        assertTrue(xml.contains("<os>android</os>"));
        assertTrue(xml.contains("<app>tripozo</app>"));
        // The captured legacy fixture shows what legacy sent instead (AGT):
        assertNotEquals(requestPin(REQ_MOB), xml,
                "must differ from legacy here — this is the reported fix");
        assertTrue(requestPin(REQ_MOB).contains("<initChannel>AGT</initChannel>"),
                "sanity: legacy fixture proves the forced-AGT gap");
    }

    @Test
    void requestXml_unknownChannel_fallsBackToAgt() {
        upstreamReturns(enc("<billFetchResponse><responseCode>001</responseCode>"
                + "</billFetchResponse>"));

        BillFetchRequest request = minimalRequest();
        BillFetchRequest.AgentDeviceInfo device = new BillFetchRequest.AgentDeviceInfo();
        device.setInitChannel("XYZ");
        request.setAgentDeviceInfo(device);

        service.fetchBill(request);

        String xml = capturedRequestXml();
        assertTrue(xml.contains("<initChannel>AGT</initChannel>"),
                "unknown channel must fall back to AGT: " + xml);
    }

    @Test
    void requestXml_nullChannel_defaultsToAgt() {
        upstreamReturns(enc("<billFetchResponse><responseCode>001</responseCode>"
                + "</billFetchResponse>"));

        BillFetchRequest request = minimalRequest();
        request.setAgentDeviceInfo(new BillFetchRequest.AgentDeviceInfo());

        service.fetchBill(request);

        String xml = capturedRequestXml();
        assertTrue(xml.contains("<initChannel>AGT</initChannel>"));
        assertTrue(xml.contains("<ip>192.168.2.183</ip>"), "F3 ip default");
        assertTrue(xml.contains("<mac>01-23-45-67-89-ab</mac>"), "F3 mac default");
    }

    // --- F2/F3: config-driven defaults ---------------------------------------

    @Test
    void agentIdAbsent_usesConfiguredAgentId() {
        upstreamReturns(enc("<billFetchResponse><responseCode>001</responseCode>"
                + "</billFetchResponse>"));

        service.fetchBill(minimalRequest());

        assertTrue(capturedRequestXml().contains("<agentId>" + AGENT_ID + "</agentId>"),
                "F2: agent id must come from config");
    }

    @Test
    void agentIdPresent_clientValueForwardedUntouched() {
        upstreamReturns(enc("<billFetchResponse><responseCode>001</responseCode>"
                + "</billFetchResponse>"));

        BillFetchRequest request = minimalRequest();
        request.setAgentId("CLIENTAGENT000000009");

        service.fetchBill(request);

        assertTrue(capturedRequestXml()
                .contains("<agentId>CLIENTAGENT000000009</agentId>"),
                "client-provided agent id must be forwarded (legacy behavior)");
    }

    // --- Upstream wire shape ---------------------------------------------------

    @Test
    void upstreamFormShape_exactUrlHeadersAndFields() {
        upstreamReturns(enc("<billFetchResponse><responseCode>001</responseCode>"
                + "</billFetchResponse>"));

        service.fetchBill(minimalRequest());

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), any(), eq(String.class));

        assertEquals("http://localhost:9/extBillCntrl/billFetchRequest/xml",
                urlCaptor.getValue(),
                "bill-fetch posts to {base}{endpoint} with NO query string");

        HttpEntity<MultiValueMap<String, String>> entity = capturedEntity();
        assertEquals(MediaType.APPLICATION_FORM_URLENCODED,
                entity.getHeaders().getContentType());

        MultiValueMap<String, String> body = entity.getBody();
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                new ArrayList<>(body.keySet()),
                "form field names and insertion order must match legacy exactly");
        assertEquals("TESTACCESSCODE0001", body.getFirst("accessCode"));
        assertEquals("1.0", body.getFirst("ver"));
        assertEquals("TESTINSTITUTE01", body.getFirst("instituteId"));
        assertEquals(35, body.getFirst("requestId").length(),
                "requestId must be the legacy 35-char format");
        // encRequest must decrypt back to the marshalled request:
        assertFalse(capturedRequestXml().isEmpty());
    }

    // --- Response handling -----------------------------------------------------

    @Test
    void response_directHex_parsedWithLocalRequestId() throws Exception {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));

        BillFetchResponse response = service.fetchBill(minimalRequest());

        assertEquals("001", response.getResponseCode());
        assertEquals("E001", response.getErrorInfo().getError().get(0).getErrorCode());
        assertEquals("Mobile number required",
                response.getErrorInfo().getError().get(0).getErrorMessage());
        assertNotNull(response.getRequestId());
        assertEquals(35, response.getRequestId().length(),
                "requestId is the locally generated id (legacy sets it post-parse)");
        assertNull(response.getBillerResponse());
        assertNull(response.getAdditionalInfo());
    }

    @Test
    void response_apiXmlWrapped_parsed() {
        String hex = enc(fixture("legacy-fetch-E136.xml"));
        upstreamReturns("<ApiResponse><success>true</success><message>OK</message>"
                + "<data>" + hex + "</data></ApiResponse>");

        BillFetchResponse response = service.fetchBill(minimalRequest());

        assertEquals("001", response.getResponseCode());
        assertEquals("E136", response.getErrorInfo().getError().get(0).getErrorCode());
    }

    @Test
    void response_apiSuccessFalse_throwsExactApiErrorMessage() {
        upstreamReturns("<ApiResponse><success>false</success>"
                + "<message>Down for maintenance</message></ApiResponse>");

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertEquals("API error: Down for maintenance", ex.getMessage());
    }

    @Test
    void response_emptyBody_throwsExactLegacyMessage() {
        upstreamReturns("");

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertEquals("Empty response received", ex.getMessage());
    }

    @Test
    void response_blankBody_throwsNoEncryptedData() {
        upstreamReturns("   ");

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertEquals("No encrypted data in response", ex.getMessage());
    }

    @Test
    void response_malformedXml_wrappedAsFailedToFetchBill() {
        upstreamReturns(enc("<not-xml-at-all"));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertTrue(ex.getMessage().startsWith("Failed to fetch bill: XML parsing failed"),
                "legacy wraps parse failures: " + ex.getMessage());
    }

    // --- Access-denied retry loop ----------------------------------------------

    @Test
    void accessDenied_twiceThenOk_retriesThreeTimesWithFreshRequestIds()
            throws Exception {
        String ok = enc(fixture("legacy-fetch-E001.xml"));
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML))
                .thenReturn(ResponseEntity.ok(ok));

        BillFetchResponse response = service.fetchBill(minimalRequest());

        assertEquals("001", response.getResponseCode());
        verify(restTemplate, times(3)).postForEntity(anyString(), any(), eq(String.class));

        List<String> ids = new ArrayList<>();
        for (HttpEntity<MultiValueMap<String, String>> entity : capturedAllEntities()) {
            ids.add(entity.getBody().getFirst("requestId"));
        }
        assertEquals(3, ids.size());
        assertEquals(3, new HashSet<>(ids).size(),
                "each retry must use a fresh requestId (legacy behavior)");
    }

    @Test
    void accessDenied_threeTimes_throwsExactLegacyMessage() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertEquals("BillAvenue gateway returned an HTML 'Access Denied' page. "
                + "Please retry in a few seconds.", ex.getMessage());
        verify(restTemplate, times(3)).postForEntity(anyString(), any(), eq(String.class));
    }

    @SuppressWarnings("unchecked")
    private List<HttpEntity<MultiValueMap<String, String>>> capturedAllEntities() {
        ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, times(3)).postForEntity(anyString(), captor.capture(),
                eq(String.class));
        return captor.getAllValues();
    }

    @Test
    void upstreamConnectionFailure_wrappedAsFailedToFetchBill() {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new ResourceAccessException("I/O error: connection refused"));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.fetchBill(minimalRequest()));

        assertTrue(ex.getMessage().startsWith("Failed to fetch bill: "),
                "legacy generic-catch wrapper: " + ex.getMessage());
    }

    // --- Audit save (auth-gated, legacy behavior) -------------------------------

    private void authenticateAs(final String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(email, "n/a", "USER"));
    }

    private User user(final Long id, final String email) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        return user;
    }

    @Test
    void save_authenticatedUser_persistsFullGraph() throws Exception {
        upstreamReturns(enc(SUCCESS_XML));
        User user = user(42L, "retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com"))
                .thenReturn(Optional.of(user));
        BillerInfo cached = new BillerInfo();
        cached.setBillerId(BILLER_ID);
        cached.setBillerName("Electricity_Dummy");
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(cached));
        authenticateAs("retailer@test.com");

        BillFetchResponse response = service.fetchBill(minimalRequest());
        assertEquals("000", response.getResponseCode());

        ArgumentCaptor<BillFetch> captor = ArgumentCaptor.forClass(BillFetch.class);
        verify(billFetchRepository).save(captor.capture());
        BillFetch saved = captor.getValue();

        assertEquals(user, saved.getUser());
        assertEquals(BILLER_ID, saved.getBillerId());
        assertEquals("Electricity_Dummy", saved.getBillerName(),
                "billerName comes from the MDM cache (legacy lookup)");
        assertEquals("000", saved.getResponseCode());
        assertEquals(35, saved.getRequestId().length());
        assertTrue(saved.getRawResponse().contains("<billFetchResponse>"));
        assertEquals(1, saved.getInputParams().size());
        assertEquals("CustomerId", saved.getInputParams().get(0).getParamName());
        assertEquals("12345", saved.getInputParams().get(0).getParamValue());

        assertNotNull(saved.getBillerResponse());
        assertEquals("900", saved.getBillerResponse().getBillAmount());
        assertEquals("INV-001", saved.getBillerResponse().getBillNumber());
        assertEquals("Test Customer", saved.getBillerResponse().getCustomerName());
        assertTrue(saved.getBillerResponse().getAmountOptions()
                .contains("\"amountName\":\"Plan 1 Amount\""),
                "amountOptions stored as JSON (legacy ObjectMapper)");
        assertTrue(saved.getAdditionalInfo().contains("\"infoName\":\"Plan 3 Summary\""),
                "additionalInfo stored as JSON (legacy ObjectMapper)");
    }

    @Test
    void save_anonymous_skipsSave() {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));
        SecurityContextHolder.clearContext();

        service.fetchBill(minimalRequest());

        verify(billFetchRepository, never()).save(any());
    }

    @Test
    void save_unknownEmail_skipsSave() {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));
        when(userRepository.findByEmail("ghost@test.com")).thenReturn(Optional.empty());
        authenticateAs("ghost@test.com");

        service.fetchBill(minimalRequest());

        verify(billFetchRepository, never()).save(any());
    }

    @Test
    void save_failure_isSwallowed_responseStillReturned() throws Exception {
        upstreamReturns(enc(SUCCESS_XML));
        User user = user(7L, "retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com"))
                .thenReturn(Optional.of(user));
        when(billFetchRepository.save(any()))
                .thenThrow(new RuntimeException("db down"));
        authenticateAs("retailer@test.com");

        BillFetchResponse response = assertDoesNotThrow(
                () -> service.fetchBill(minimalRequest()));

        assertEquals("000", response.getResponseCode(),
                "save failures must never fail the response (legacy try/catch)");
    }

    @Test
    void save_errorResponseCode001_stillSaves() throws Exception {
        upstreamReturns(enc(fixture("legacy-fetch-E001.xml")));
        User user = user(9L, "retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com"))
                .thenReturn(Optional.of(user));
        authenticateAs("retailer@test.com");

        service.fetchBill(minimalRequest());

        ArgumentCaptor<BillFetch> captor = ArgumentCaptor.forClass(BillFetch.class);
        verify(billFetchRepository).save(captor.capture());
        assertEquals("001", captor.getValue().getResponseCode(),
                "legacy saves every completed round-trip, regardless of responseCode");
        assertNull(captor.getValue().getBillerName(),
                "biller not cached -> billerName null (legacy)");
    }

    // --- Success-path JSON order (Jackson declaration-order pin) ----------------

    @Test
    void successResponse_jsonKeyOrder_matchesLegacyDeclarationOrder() throws Exception {
        upstreamReturns(enc(SUCCESS_XML));

        BillFetchResponse response = service.fetchBill(minimalRequest());

        String json = new ObjectMapper().writeValueAsString(response);
        assertTrue(json.startsWith("{\"responseCode\":\"000\",\"requestId\":\""),
                "top-level order must be responseCode,requestId,… — got: "
                        + json.substring(0, Math.min(80, json.length())));
        assertTrue(json.contains(
                        "\"inputParams\":{\"input\":[{\"paramName\":\"MOBILE NUMBER\","
                                + "\"paramValue\":\"8004480444\"}]}"),
                "inputParams echo must serialize in declaration order");
        assertTrue(json.contains(
                        "\"billerResponse\":{\"amountOptions\":{\"option\":["
                                + "{\"amountName\":\"Plan 1 Amount\","
                                + "\"amountValue\":\"900\"}"),
                "billerResponse order must be amountOptions first (legacy declaration)");
        assertTrue(json.contains("\"additionalInfo\":{\"info\":[{\"infoName\":"
                + "\"Plan 3 Summary\",\"infoValue\":\"Plan id: 303\"}]}"));
        assertFalse(json.contains("\"selectionType\""),
                "no invented fields — legacy DTO field set only");
    }

    // --- fetch-support gate (fix 4, user decision 2026-12-27) ------------------

    @Test
    void gate_notSupportedCachedBiller_throwsCustomException_beforeAnyUpstreamCall() {
        final BillerInfo cached = new BillerInfo();
        cached.setBillerId(BILLER_ID);
        cached.setBillerName("Electricity_Dummy");
        cached.setBillerFetchRequirement("NOT_SUPPORTED");
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(cached));

        final BillFetchNotSupportedException ex =
                assertThrows(BillFetchNotSupportedException.class,
                        () -> service.fetchBill(minimalRequest()));

        assertEquals("Bill fetch is not supported for biller: " + BILLER_ID,
                ex.getMessage());
        // rejected BEFORE the legacy try/catch → no upstream call, no save
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
        verify(billFetchRepository, never()).save(any());
    }

    @Test
    void gate_cacheMissOrSupportedBiller_passesThroughToUpstream() {
        // cache miss (unstubbed mock → Optional.empty) — the CU's VE006
        // fast-fail path must stay byte-identical
        upstreamReturns(enc(SUCCESS_XML));

        final BillFetchResponse response = service.fetchBill(minimalRequest());

        assertEquals("000", response.getResponseCode());
        verify(restTemplate).postForEntity(anyString(), any(), eq(String.class));

        // cached biller with a SUPPORTED requirement → also passes through
        final BillerInfo cached = new BillerInfo();
        cached.setBillerId(BILLER_ID);
        cached.setBillerName("Electricity_Dummy");
        cached.setBillerFetchRequirement("MANDATORY");
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(cached));

        final BillFetchResponse second = service.fetchBill(minimalRequest());

        assertEquals("000", second.getResponseCode());
        verify(restTemplate, times(2)).postForEntity(anyString(), any(), eq(String.class));
    }
}
