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
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.BillPaymentResponse;
import com.billavenue.bbps.dto.GeneratePaymentRequest;
import com.billavenue.bbps.entity.BillPayment;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link BillPaymentService} — legacy behavior branches with a
 * mocked upstream (no network, no DB, no SMS). Covers the local
 * {@code /generate-payment-request} mapping (byte-pinned against the captured
 * live legacy response), the outbound payment wire (form shape + marshalled
 * XML byte pin), the document-driven fixes P1–P3, the > ₹50k remitter rules,
 * the SAME-requestId retry (money safety), save paths and SMS gating.
 */
@ExtendWith(MockitoExtension.class)
class BillPaymentServiceTest {

    private static final String AGENT_ID = "CC01CC01513515340681";
    private static final String BILLER_ID = "DELECTRICITY01";
    private static final String FIXTURE_REQUEST_ID = "FIXTURE000000000000000000000001";

    private static final String SUCCESS_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><ExtBillPayResponse>"
            + "<responseCode>000</responseCode><responseReason>Successful</responseReason>"
            + "<txnRefId>CC013194BAAE00044817</txnRefId>"
            + "<approvalRefNumber>12345037</approvalRefNumber>"
            + "<txnRespType>FORWARD TYPE RESPONSE</txnRespType>"
            + "<CustConvFee>0</CustConvFee><RespAmount>100000</RespAmount>"
            + "<RespBillDate>2016-07-01</RespBillDate><RespBillNumber>12303037</RespBillNumber>"
            + "<RespCustomerName>Ashish</RespCustomerName></ExtBillPayResponse>";

    private static final String ERROR_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><ExtBillPayResponse>"
            + "<responseCode>001</responseCode><errorInfo><error>"
            + "<errorCode>E031</errorCode><errorMessage>Mobile number invalid</errorMessage>"
            + "</error></errorInfo></ExtBillPayResponse>";

    private static final String ACCESS_DENIED_HTML =
            "<!DOCTYPE html><html><body>Unauthorized Access Detected</body></html>";

    @Mock
    private BillerInfoRepository billerInfoRepository;

    @Mock
    private BillerInfoService billerInfoService;

    @Mock
    private BillPaymentRepository billPaymentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private SmsService smsService;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private BillPaymentService service;
    private ValidationLinkStore validationLinkStore;

    private static String fixture(final String name) {
        try (InputStream in = BillPaymentServiceTest.class
                .getResourceAsStream("/compat/" + name)) {
            if (in == null) {
                throw new IllegalStateException("fixture missing: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("[\\r\\n]+$", "");
        } catch (IOException e) {
            throw new IllegalStateException("fixture unreadable: " + name, e);
        }
    }

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        validationLinkStore = new ValidationLinkStore();
        config = new BillAvenueConfig();
        config.setAgentId(AGENT_ID);
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        config.setBaseUrl("http://localhost:9");
        config.setDefaultDeviceIp("192.168.2.183");
        config.setDefaultDeviceMac("01-23-45-67-89-ab");
        service = new BillPaymentService(config, encryptionService, new RequestIdGenerator(),
                restTemplate, billerInfoRepository, billerInfoService, billPaymentRepository,
                userRepository, new ObjectMapper(), smsService, new CCF1CalculationService(),
                validationLinkStore);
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

    private GeneratePaymentRequest generateRequest() {
        try {
            return new ObjectMapper().readValue(fixture("legacy-pay-genreq-req.json"),
                    GeneratePaymentRequest.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The captured legacy response's {@code data} payload (envelope stripped). */
    private String expectedGenerateData() {
        final String full = fixture("legacy-pay-genreq.json");
        final String prefix = "{\"success\":true,"
                + "\"message\":\"Payment request generated successfully\",\"data\":";
        final String suffix = ",\"error\":null}";
        assertTrue(full.startsWith(prefix), "fixture prefix mismatch: " + full.substring(0, 60));
        assertTrue(full.endsWith(suffix), "fixture suffix mismatch");
        return full.substring(prefix.length(), full.length() - suffix.length());
    }

    private BillPaymentRequest paymentRequestFromFixture() {
        try {
            return new ObjectMapper().readValue(expectedGenerateData(), BillPaymentRequest.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private HttpEntity<MultiValueMap<String, String>> capturedEntity() {
        ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));
        return captor.getValue();
    }

    private String capturedRequestXml() {
        final String enc = capturedEntity().getBody().getFirst("encRequest");
        return encryptionService.decrypt(enc, config.getWorkingKey(), config.getIv());
    }

    // --- generate-payment-request (local mapping, byte-pinned) -----------------

    @Test
    void generate_fullMapping_isByteIdenticalToCapturedLegacyResponse() throws Exception {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(generateRequest());

        assertEquals(expectedGenerateData(), new ObjectMapper().writeValueAsString(paymentRequest),
                "generate output must be byte-identical to the live legacy response data");
    }

    @Test
    void generate_mandatoryFetch_reusesFetchRequestIdAsPaymentRefId() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(generateRequest());

        assertEquals(FIXTURE_REQUEST_ID, paymentRequest.getPaymentRefId(),
                "doc line 1552: MANDATORY-fetch billers reuse the fetch requestId");
    }

    @Test
    void generate_paymentOnlyBiller_generatesFresh35CharPaymentRefId() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(generateRequest());

        assertEquals(35, paymentRequest.getPaymentRefId().length(),
                "fresh id must be the legacy 35-char format");
        assertNotEquals(FIXTURE_REQUEST_ID, paymentRequest.getPaymentRefId(),
                "payment-only billers must NOT reuse the fetch id");
    }

    @Test
    void generate_selectedAmountOption_overridesFirstOptionAmountAndTag() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final GeneratePaymentRequest request = generateRequest();
        request.setSelectedAmountOption("Plan 2 Amount");

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(request);

        assertEquals(4900L, paymentRequest.getAmountInfo().getAmount(),
                "selected option value must drive the payment amount");
        assertEquals(1, paymentRequest.getAmountInfo().getAmountTags().size());
        assertEquals("Plan 2 Amount",
                paymentRequest.getAmountInfo().getAmountTags().get(0).getTagName());
        assertEquals("4900",
                paymentRequest.getAmountInfo().getAmountTags().get(0).getTagValue());
    }

    @Test
    void generate_noPaymentMode_defaultsToCash_quickPaySplitPayN() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final GeneratePaymentRequest request = generateRequest();
        request.setPaymentMode(null);

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(request);

        assertEquals("Cash", paymentRequest.getPaymentMethod().getPaymentMode());
        assertEquals("N", paymentRequest.getPaymentMethod().getQuickPay());
        assertEquals("N", paymentRequest.getPaymentMethod().getSplitPay());
        assertEquals("Remarks", paymentRequest.getPaymentInfo().getInfo().get(0).getInfoName());
        assertEquals("Received", paymentRequest.getPaymentInfo().getInfo().get(0).getInfoValue());
    }

    @Test
    void generate_missingBillFetchResponse_throwsLikeLegacy_npeTo500() {
        final GeneratePaymentRequest request = generateRequest();
        request.setBillFetchResponse(null);

        // Legacy dereferences it in the controller log line AND here → NPE →
        // catch-all 500 (approved redacted message) — no null guards added.
        assertThrows(NullPointerException.class,
                () -> service.generatePaymentRequest(request));
    }

    @Test
    void generate_missingAgentIdAndDeviceInfo_defaultsFromConfigLikeFetchAndPay() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        // A client that treats agent identity/device as server-owned config
        // (the new web UI) omits both — fetch() and makePayment() already
        // default them from config; generate must not NPE → 500 (live-proven
        // 2026-12-30).
        final GeneratePaymentRequest request = generateRequest();
        request.getBillFetchRequest().setAgentId(null);
        request.getBillFetchRequest().setAgentDeviceInfo(null);

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(request);

        assertEquals(AGENT_ID, paymentRequest.getAgentId(),
                "agent id must default from config (same env value as fetch/pay)");
        assertNotNull(paymentRequest.getAgentDeviceInfo(),
                "device info must be built when the client omits it");
        assertEquals("AGT", paymentRequest.getAgentDeviceInfo().getInitChannel(),
                "init channel must default to AGT (same as makePayment)");
        assertEquals("192.168.2.183", paymentRequest.getAgentDeviceInfo().getIp(),
                "device ip must default from config");
        assertEquals("01-23-45-67-89-ab", paymentRequest.getAgentDeviceInfo().getMac(),
                "device mac must default from config");
    }

    private BillerInfo cachedBiller(final String fetchRequirement) {
        final BillerInfo billerInfo = new BillerInfo();
        billerInfo.setBillerId(BILLER_ID);
        billerInfo.setBillerName("Electricity_Dummy");
        billerInfo.setBillerAdhoc("false");
        billerInfo.setBillerFetchRequirement(fetchRequirement);
        return billerInfo;
    }

    // --- makePayment: outbound wire --------------------------------------------

    @Test
    void paymentXml_isByteIdenticalToLegacyPropOrder() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        service.makePayment(paymentRequestFromFixture());

        final String expected = "<billPaymentRequest>"
                + "<agentId>" + AGENT_ID + "</agentId>"
                + "<billerAdhoc>false</billerAdhoc>"
                + "<agentDeviceInfo><ip>192.168.2.73</ip><initChannel>AGT</initChannel>"
                + "<mac>01-23-45-67-89-ab</mac></agentDeviceInfo>"
                + "<customerInfo><customerMobile>9892506507</customerMobile>"
                + "<customerEmail>test@example.com</customerEmail>"
                + "<customerAdhaar></customerAdhaar><customerPan></customerPan></customerInfo>"
                + "<billerId>" + BILLER_ID + "</billerId>"
                + "<inputParams><input><paramName>CustomerId</paramName>"
                + "<paramValue>12345</paramValue></input></inputParams>"
                + "<billerResponse><billAmount>900</billAmount>"
                + "<billDate>01-12-2026</billDate><billNumber>INV-001</billNumber>"
                + "<billPeriod>Dec-2026</billPeriod><customerName>Test Customer</customerName>"
                + "<dueDate>15-12-2026</dueDate><amountOptions>"
                + "<option><amountName>Plan 1 Amount</amountName><amountValue>900</amountValue>"
                + "</option><option><amountName>Plan 2 Amount</amountName>"
                + "<amountValue>4900</amountValue></option></amountOptions></billerResponse>"
                + "<additionalInfo><info><infoName>Plan 3 Summary</infoName>"
                + "<infoValue>Plan id: 303</infoValue></info></additionalInfo>"
                + "<paymentRefId>" + FIXTURE_REQUEST_ID + "</paymentRefId>"
                + "<amountInfo><amount>900</amount><currency>356</currency>"
                + "<custConvFee>0</custConvFee>"
                + "<amountTags><tagName>Plan 1 Amount</tagName><tagValue>900</tagValue>"
                + "</amountTags></amountInfo>"
                + "<paymentMethod><paymentMode>Cash</paymentMode><quickPay>N</quickPay>"
                + "<splitPay>N</splitPay></paymentMethod>"
                + "<paymentInfo><info><infoName>Remarks</infoName>"
                + "<infoValue>Received</infoValue></info></paymentInfo>"
                + "</billPaymentRequest>";

        assertEquals(expected, capturedRequestXml(),
                "outbound payment XML must follow the legacy propOrder byte for byte");
    }

    @Test
    void paymentXml_p3_alwaysCarriesPaymentRefId_evenWithoutGenerate() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setPaymentRefId(null); // caller skipped /generate-payment-request

        service.makePayment(request);

        final String xml = capturedRequestXml();
        final String requestId = capturedEntity().getBody().getFirst("requestId");
        assertTrue(xml.contains("<paymentRefId>" + requestId + "</paymentRefId>"),
                "doc line 997: PaymentRefId tag is mandatory for ALL transactions — "
                        + "XML must carry it, got: " + xml);
        assertEquals(35, requestId.length());
        assertEquals(request.getPaymentRefId(), requestId,
                "the tag and the transport requestId must be the same id");
    }

    @Test
    void paymentFormShape_exactUrlHeadersAndFields() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        service.makePayment(paymentRequestFromFixture());

        final ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), any(), eq(String.class));

        assertEquals("http://localhost:9/extBillPayCntrl/billPayRequest/xml",
                urlCaptor.getValue(),
                "bill-payment posts to {base}{endpoint} with NO query string");

        final HttpEntity<MultiValueMap<String, String>> entity = capturedEntity();
        assertEquals(MediaType.APPLICATION_FORM_URLENCODED,
                entity.getHeaders().getContentType());

        final MultiValueMap<String, String> body = entity.getBody();
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                new ArrayList<>(body.keySet()),
                "form field names and insertion order must match legacy exactly");
        assertEquals("TESTACCESSCODE0001", body.getFirst("accessCode"));
        assertEquals("1.0", body.getFirst("ver"));
        assertEquals("TESTINSTITUTE01", body.getFirst("instituteId"));
        assertEquals(FIXTURE_REQUEST_ID, body.getFirst("requestId"),
                "the client's paymentRefId becomes the transport requestId");
    }

    @Test
    void payment_defaults_p1AgentIdFromConfig_p2DeviceFromConfig() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = new BillPaymentRequest();
        request.setBillerId(BILLER_ID);
        final BillPaymentRequest.CustomerInfo customer = new BillPaymentRequest.CustomerInfo();
        customer.setCustomerMobile("9892506507");
        request.setCustomerInfo(customer);
        final BillPaymentRequest.AmountInfo amountInfo = new BillPaymentRequest.AmountInfo();
        amountInfo.setAmount(100L);
        request.setAmountInfo(amountInfo);
        final BillPaymentRequest.PaymentMethod method = new BillPaymentRequest.PaymentMethod();
        method.setPaymentMode("Cash");
        request.setPaymentMethod(method);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<agentId>" + AGENT_ID + "</agentId>"),
                "P1: agent id must come from config — " + xml);
        assertTrue(xml.contains("<initChannel>AGT</initChannel>"),
                "null channel defaults to AGT — " + xml);
        assertTrue(xml.contains("<ip>192.168.2.183</ip>"), "P2: ip default from config");
        assertTrue(xml.contains("<mac>01-23-45-67-89-ab</mac>"), "P2: mac default from config");
        assertTrue(xml.contains("<currency>356</currency>"), "currency default 356");
    }

    // --- CCF1 auto-calc (doc 3563–3727, user decision 2026-12-27) --------------

    /**
     * A biller row whose stored MDM response carries a usable
     * {@code <interchangeFeeCCF1>} block — since 2026-12-30 this is the only
     * way a mandatory CCF1 can be calculated (remediation guide §4/P0: no
     * shared default fees any more), so every auto-calc test supplies the
     * biller's own fees.
     */
    private BillerInfo billerWithFees(final String billerId, final String category,
                                      final String flatFee, final String percentFee) {
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId(billerId);
        biller.setBillerCategory(category);
        biller.setRawResponse("<billerInfoResponse><biller><interchangeFeeCCF1>"
                + "<feeCode>CCF1</feeCode><feeDirection>C2B</feeDirection>"
                + "<flatFee>" + flatFee + "</flatFee>"
                + "<percentFee>" + percentFee + "</percentFee>"
                + "<feeMinAmt>1</feeMinAmt><feeMaxAmt>2147483647</feeMaxAmt>"
                + "</interchangeFeeCCF1></biller></billerInfoResponse>");
        return biller;
    }

    @Test
    void payment_ccf1_autoCalculatedForStatBiller_whenAbsent() {
        // no cache row → the payment path refreshes the master data first
        // (remediation guide §2) and prices from STAT's own fees:
        // 10000 × 0.00% + flat 100 = 100 → +18% GST = 118 (doc Ccf1!D6/E6)
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        when(billerInfoService.resolveAndPersist("STAT00001NATUM"))
                .thenReturn(Optional.of(
                        billerWithFees("STAT00001NATUM", "NCMC Recharge", "100", "0.00")));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("STAT00001NATUM"); // NCMC Recharge category
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<CCF1>118</CCF1>"),
                "CCF1 tag is mandatory for STAT (NCMC) billers and must use the "
                        + "biller's own fees — " + xml);
    }

    @Test
    void payment_ccf1_clientProvidedValueWins_neverOverwritten() {
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("STAT00001NATUM");
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1("777"); // client sent its own fee

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<CCF1>777</CCF1>"),
                "a client-provided CCF1 must pass through untouched — " + xml);
        assertTrue(!xml.contains("<CCF1>259</CCF1>"),
                "auto-calc must not overwrite the client value — " + xml);
    }

    @Test
    void payment_ccf1_notCalculatedForNonTriggerBiller() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAmountInfo().setCCF1(null);
        // BILLER_ID = DELECTRICITY01 — not STAT/PREP/NATI → no tag at all
        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(!xml.contains("<CCF1>"),
                "non-CCF1 categories must not gain a CCF1 tag — " + xml);
    }

    @Test
    void payment_ccf1_prepBiller_triggers() {
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        when(billerInfoService.resolveAndPersist("MPREP0000NAT8K"))
                .thenReturn(Optional.of(
                        billerWithFees("MPREP0000NAT8K", "Prepaid Meter", "500", "0.00")));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("MPREP0000NAT8K"); // contains "PREP" → Prepaid Meter
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        // biller fees 500 / 0.00% → 500 → +18% = 590
        assertTrue(capturedRequestXml().contains("<CCF1>590</CCF1>"),
                "PREP (Prepaid Meter) billers must gain the CCF1 tag priced "
                        + "from their own fees");
    }

    @Test
    void payment_ccf1_natiBiller_triggers() {
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        when(billerInfoService.resolveAndPersist("NATI00027NATIS"))
                .thenReturn(Optional.of(
                        billerWithFees("NATI00027NATIS", "National Pension System",
                                "100", "1.2")));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("NATI00027NATIS"); // doc payment example 3644 (NPS)
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        // doc worked example (3608–3621): (10000*1.2/100)+100 = 220;
        // 220 + 18% = 259.6 → floor → 259
        assertTrue(capturedRequestXml().contains("<CCF1>259</CCF1>"),
                "NATI (NPS) billers must gain the CCF1 tag");
    }

    @Test
    void payment_ccf1_noAmount_noCalculation_noTag() {
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("STAT00001NATUM");
        request.getAmountInfo().setAmount(null); // no amount → no fee basis
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(!xml.contains("<CCF1>"),
                "without an amount the fee cannot be calculated — " + xml);
    }

    @Test
    void payment_ccf1_usesBillerMdmFees_whenCachedMdmHasFeeBlock() {
        // live UAT proof 2026-12-28: PREP00000NAT8K MDM = flatFee 500 /
        // percentFee 0.00 → 500 + 18% GST = 590; the default-fee 330 was
        // rejected by the CU with E086 "CCF1 mismatch"
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("PREP00000NAT8K");
        biller.setRawResponse("<billerInfoResponse><biller><interchangeFeeCCF1>"
                + "<feeCode>CCF1</feeCode><feeDirection>C2B</feeDirection>"
                + "<flatFee>500</flatFee><percentFee>0.00</percentFee>"
                + "<feeMinAmt>1</feeMinAmt><feeMaxAmt>999999999</feeMaxAmt>"
                + "</interchangeFeeCCF1></biller></billerInfoResponse>");
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(biller));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        request.getAmountInfo().setAmount(15000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        assertTrue(capturedRequestXml().contains("<CCF1>590</CCF1>"),
                "per-biller MDM fees must override the defaults — "
                        + capturedRequestXml());
    }

    @Test
    void payment_ccf1_mdmFeesAbsentInCachedResponse_blocksPayment() {
        // remediation guide §4/P0 (2026-12-30): a mandatory CCF1 with no
        // usable <interchangeFeeCCF1> block must NOT be priced with the
        // shared example fees (100 / 1.2) — for STAT that sent 259 instead
        // of the doc's 118 and the CU answered E086. The payment now stops
        // before any upstream call, i.e. before the wallet is debited.
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("PREP00000NAT8K");
        biller.setBillerCategory("Prepaid Meter");
        biller.setRawResponse("<billerInfoResponse><biller><billerId>"
                + "PREP00000NAT8K</billerId></biller></billerInfoResponse>");
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(biller));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1(null);

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(request));
        assertTrue(ex.getMessage().contains("CCF1 configuration unavailable"),
                "the failure must name the configuration problem: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("PREP00000NAT8K"),
                "the failure must name the biller: " + ex.getMessage());
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    // --- CCF1 "0" placeholder fix (2026-12-29, user-approved) -----------------

    @Test
    void payment_ccf1_zeroPlaceholderOnPrepBiller_recalculated() {
        // the prepaid payment-request builder pins CCF1="0" (legacy byte-pin);
        // live-reproduced 2026-12-29: "0" skipped the auto-calc and the CU
        // answered E086 "CCF1 mismatch" — for MANDATORY categories "0" is
        // treated as absent and the fee is computed
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        when(billerInfoService.resolveAndPersist("PREP00000NAT8K"))
                .thenReturn(Optional.of(
                        billerWithFees("PREP00000NAT8K", "Prepaid Meter", "500", "0.00")));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        request.getAmountInfo().setAmount(15000L);
        request.getAmountInfo().setCCF1("0"); // builder placeholder

        service.makePayment(request);

        final String xml = capturedRequestXml();
        // PREP's own fees on 15000: flat 500 + 0.00% → 500 → +18% = 590
        assertTrue(xml.contains("<CCF1>590</CCF1>"),
                "a '0' placeholder on a CCF1-MANDATORY biller must be "
                        + "recalculated from the biller's fees — " + xml);
        assertTrue(!xml.contains("<CCF1>0</CCF1>"),
                "the placeholder must not reach the CU — " + xml);
    }

    @Test
    void payment_ccf1_zeroOnNonMandatoryBiller_clientWins() {
        // DTH-style biller (not STAT/PREP/NATI): the builder's "0" is a
        // legitimate client value there — CU accepts it (live: reached the
        // biller stage, BPR005) and must keep receiving it
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAmountInfo().setAmount(12300L);
        request.getAmountInfo().setCCF1("0");

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<CCF1>0</CCF1>"),
                "non-mandatory billers keep the client '0' — " + xml);
        assertTrue(!xml.contains("<CCF1>259</CCF1>"),
                "no auto-calc outside the three categories — " + xml);
    }

    @Test
    void payment_ccf1_nonZeroClientValueOnPrepBiller_clientWins() {
        // client-wins rule must survive the fix: only the literal "0" is
        // reinterpreted, any real fee passes through untouched
        when(billerInfoRepository.findById(anyString())).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        request.getAmountInfo().setAmount(15000L);
        request.getAmountInfo().setCCF1("777");

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<CCF1>777</CCF1>"),
                "a real client fee must pass through — " + xml);
        assertTrue(!xml.contains("<CCF1>259</CCF1>"),
                "auto-calc must not overwrite a real client value — " + xml);
    }

    // --- MDM-category routing (audit P1, user-approved 2026-12-29) ------------

    @Test
    void payment_ccf1_mdmCategoryMandatory_onNonPrefixedId_autoCalcs() {
        // doc 3566–3568: applicability is by CATEGORY — a cached biller whose
        // ID carries no STAT/PREP/NATI prefix still auto-calcs when its MDM
        // biller_category says Prepaid Meter (prefix can no longer miss)
        final BillerInfo biller =
                billerWithFees("XYZ00000NAT01", "Prepaid Meter", "100", "0.00");
        when(billerInfoRepository.findById("XYZ00000NAT01"))
                .thenReturn(Optional.of(biller));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("XYZ00000NAT01");
        request.getAmountInfo().setAmount(10000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        // 10000 × 0.00% + flat 100 = 100 → +18% = 118
        assertTrue(xml.contains("<CCF1>118</CCF1>"),
                "MDM category must win over the missing prefix — " + xml);
    }

    @Test
    void payment_ccf1_mdmCategorySaysNotMandatory_prefixOverruled_noAutoCalc() {
        // the mirror case: ID contains PREP but the MDM category is DTH →
        // NOT CCF1-mandatory → the tag stays absent (doc: category governs)
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("PREP00000NAT8K");
        biller.setBillerCategory("DTH");
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(biller));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        request.getAmountInfo().setAmount(15000L);
        request.getAmountInfo().setCCF1(null);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(!xml.contains("<CCF1>"),
                "a non-mandatory MDM category must suppress the auto-calc — "
                        + xml);
    }

    @Test
    void generateDto_customerInfo_acceptsRemitterNameWireAndDerivedNames() throws Exception {
        // regression for the live 400 2026-12-28: the strict mapper rejected
        // "REMITTER_NAME" (Jackson derived "remitter_name" from the Lombok
        // getter) — both names must now bind, nothing else may change
        final ObjectMapper mapper = new ObjectMapper();

        final GeneratePaymentRequest wireName = mapper.readValue(
                "{\"billFetchRequest\":{\"customerInfo\":"
                        + "{\"customerMobile\":\"9999999999\","
                        + "\"REMITTER_NAME\":\"Shrinivas\"}}}",
                GeneratePaymentRequest.class);
        assertEquals("Shrinivas", wireName.getBillFetchRequest()
                .getCustomerInfo().getREMITTER_NAME());

        final GeneratePaymentRequest derivedName = mapper.readValue(
                "{\"billFetchRequest\":{\"customerInfo\":"
                        + "{\"remitter_name\":\"Shrinivas\"}}}",
                GeneratePaymentRequest.class);
        assertEquals("Shrinivas", derivedName.getBillFetchRequest()
                .getCustomerInfo().getREMITTER_NAME());
    }

    // --- validation→payment link (E136 fix, live-proven 2026-12-28) ----------

    private BillerInfo validationMandatoryBiller() {
        // carries PREP's own fee block too: a payment for this biller always
        // reaches the mandatory-CCF1 calculation, which since 2026-12-30
        // refuses to run without the biller's fees (remediation guide §4)
        final BillerInfo biller = billerWithFees(
                "PREP00000NAT8K", "Prepaid Meter", "500", "0.00");
        biller.setBillerAdhoc("true");
        biller.setBillerFetchRequirement("NOT_SUPPORTED");
        biller.setBillerSupportBillValidation("MANDATORY");
        return biller;
    }

    @Test
    void payment_validationMandatoryBiller_reusesStoredValidationRequestId() {
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(validationMandatoryBiller()));
        upstreamReturns(enc(SUCCESS_XML));
        validationLinkStore.remember(AGENT_ID, "PREP00000NAT8K",
                "CustomerId=12345", "VALIDATION00000000000000000000000001");

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");
        // fixture inputParams = CustomerId=12345 → same signature as stored

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<paymentRefId>VALIDATION00000000000000000000000001</paymentRefId>"),
                "the payment must reuse the validation requestId — " + xml);
        assertTrue(!xml.contains("<paymentRefId>" + FIXTURE_REQUEST_ID + "</paymentRefId>"),
                "the fresh fixture id must be replaced — " + xml);
    }

    @Test
    void payment_validationMandatoryBiller_noStoredValidation_keepsClientRefId() {
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(validationMandatoryBiller()));
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setBillerId("PREP00000NAT8K");

        service.makePayment(request);

        assertTrue(capturedRequestXml()
                .contains("<paymentRefId>" + FIXTURE_REQUEST_ID + "</paymentRefId>"),
                "without a stored validation the client id stays (CU answers E136)");
    }

    @Test
    void generate_validationMandatoryBiller_paymentRefIdFromStoredValidation() {
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(validationMandatoryBiller()));
        validationLinkStore.remember(AGENT_ID, "PREP00000NAT8K",
                "CustomerId=12345", "VALIDATION00000000000000000000000001");

        final GeneratePaymentRequest generate = generateRequest();
        generate.getBillFetchRequest().setBillerId("PREP00000NAT8K");

        final BillPaymentRequest built = service.generatePaymentRequest(generate);

        assertEquals("VALIDATION00000000000000000000000001", built.getPaymentRefId(),
                "generate must hand back the validation-linked paymentRefId");
    }

    @Test
    void payment_clientChannelAndIpForwardedUntouched() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAgentDeviceInfo().setInitChannel("MOB");
        request.getAgentDeviceInfo().setIp("103.108.7.127");

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<initChannel>MOB</initChannel>"), "client channel forwarded");
        assertTrue(xml.contains("<ip>103.108.7.127</ip>"), "client ip forwarded");
    }

    // --- Remitter rules (doc 996-1004) ------------------------------------------

    @Test
    void remitter_above50k_cash_addsRemitterNameAndCashPaymentAccountInfo() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAmountInfo().setAmount(6_000_000L); // ₹60,000 in paise

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<REMITTER_NAME>Test Customer</REMITTER_NAME>"),
                "doc 1001: Remitter Name mandatory above ₹50k — " + xml);
        assertTrue(xml.contains("<infoName>Payment Account Info</infoName>"),
                "doc 1003: Payment Account Info mandatory above ₹50k");
        assertTrue(xml.contains("<infoValue>Cash Payment</infoValue>"),
                "Cash mode → the account info is the 'Cash Payment' remark");
        assertEquals("Test Customer", request.getCustomerInfo().getREMITTER_NAME());
    }

    @Test
    void remitter_above50k_nonCash_usesPaymentAsAccountInfo() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAmountInfo().setAmount(6_000_000L);
        request.getPaymentMethod().setPaymentMode("UPI");

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<infoValue>Payment</infoValue>"),
                "non-Cash modes get the generic account info — " + xml);
    }

    @Test
    void remitter_atOrBelow50k_noRemitterTags() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.getAmountInfo().setAmount(5_000_000L); // exactly ₹50,000

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertFalse(xml.contains("<REMITTER_NAME>"), "no remitter at ₹50k (rule is >)");
        assertFalse(xml.contains("Payment Account Info"), "no account info at ₹50k");
    }

    // --- Response handling -------------------------------------------------------

    @Test
    void response_directHex_parsedWithRequestIdOverwrite() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentResponse response = service.makePayment(paymentRequestFromFixture());

        assertEquals("000", response.getResponseCode());
        assertEquals("Successful", response.getResponseReason());
        assertEquals("CC013194BAAE00044817", response.getTxnRefId());
        assertEquals("12345037", response.getApprovalRefNumber());
        assertEquals("FORWARD TYPE RESPONSE", response.getTxnRespType());
        assertEquals("100000", response.getRespAmount());
        assertEquals("Ashish", response.getRespCustomerName());
        assertEquals(FIXTURE_REQUEST_ID, response.getRequestId(),
                "requestId is overwritten with the id used for the call (legacy)");
        assertNull(response.getErrorInfo());
        // doc elements legacy does NOT parse (gap report):
        assertNull(response.getVErrorRootVO());
    }

    @Test
    void response_apiXmlWrapped_parsed() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns("<ApiResponse><success>true</success><message>OK</message>"
                + "<data>" + enc(ERROR_XML) + "</data></ApiResponse>");

        final BillPaymentResponse response = service.makePayment(paymentRequestFromFixture());

        assertEquals("001", response.getResponseCode());
        assertEquals("E031", response.getErrorInfo().getError().get(0).getErrorCode());
    }

    @Test
    void response_apiSuccessFalse_throwsExactApiErrorMessage() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns("<ApiResponse><success>false</success>"
                + "<message>Down for maintenance</message></ApiResponse>");

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(paymentRequestFromFixture()));

        assertEquals("API error: Down for maintenance", ex.getMessage());
    }

    @Test
    void response_emptyBody_throwsExactLegacyMessage() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns("");

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(paymentRequestFromFixture()));

        assertEquals("Empty response received", ex.getMessage());
    }

    @Test
    void response_malformedXml_wrappedAsFailedToProcessPayment() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc("<not-xml-at-all"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(paymentRequestFromFixture()));

        assertTrue(ex.getMessage().startsWith("Failed to process payment: XML parsing failed"),
                "legacy wraps parse failures: " + ex.getMessage());
    }

    @Test
    void upstreamConnectionFailure_wrappedAsFailedToProcessPayment() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new ResourceAccessException("I/O error: connection refused"));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(paymentRequestFromFixture()));

        assertTrue(ex.getMessage().startsWith("Failed to process payment: "),
                "legacy generic-catch wrapper: " + ex.getMessage());
    }

    // --- Access-denied retry (SAME requestId — money safety) ---------------------

    @Test
    void accessDenied_twiceThenOk_retriesWithTheSameRequestId() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        final String ok = enc(SUCCESS_XML);
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML))
                .thenReturn(ResponseEntity.ok(ok));

        final BillPaymentResponse response = service.makePayment(paymentRequestFromFixture());

        assertEquals("000", response.getResponseCode());
        verify(restTemplate, times(3)).postForEntity(anyString(), any(), eq(String.class));

        final List<String> ids = new ArrayList<>();
        for (final HttpEntity<MultiValueMap<String, String>> entity : capturedAllEntities()) {
            ids.add(entity.getBody().getFirst("requestId"));
        }
        assertEquals(3, ids.size());
        assertEquals(1, new HashSet<>(ids).size(),
                "payments retry with the SAME requestId — a fresh id could double-charge "
                        + "(legacy NewBillPaymentService:278-280)");
        assertEquals(FIXTURE_REQUEST_ID, ids.get(0));
    }

    @Test
    void accessDenied_threeTimes_throwsExactPaymentSpecificMessage() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(ACCESS_DENIED_HTML));

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(paymentRequestFromFixture()));

        assertEquals("BillAvenue gateway returned an HTML 'Access Denied' page. "
                + "Please check the transaction status before retrying.", ex.getMessage(),
                "payment message differs from fetch — exact legacy wording");
        verify(restTemplate, times(3)).postForEntity(anyString(), any(), eq(String.class));
    }

    @SuppressWarnings("unchecked")
    private List<HttpEntity<MultiValueMap<String, String>>> capturedAllEntities() {
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> captor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, times(3)).postForEntity(anyString(), captor.capture(),
                eq(String.class));
        return captor.getAllValues();
    }

    // --- Audit save (auth-gated, legacy behavior) ---------------------------------

    private void authenticateAs(final String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(email, "n/a", "USER"));
    }

    private User user(final Long id, final String email) {
        final User user = new User();
        user.setId(id);
        user.setEmail(email);
        return user;
    }

    @Test
    void save_authenticatedUser_persistsFullGraph() {
        when(billerInfoRepository.findById(BILLER_ID))
                .thenReturn(Optional.of(cachedBiller("MANDATORY")));
        upstreamReturns(enc(SUCCESS_XML));
        final User user = user(42L, "retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com"))
                .thenReturn(Optional.of(user));
        authenticateAs("retailer@test.com");

        service.makePayment(paymentRequestFromFixture());

        final ArgumentCaptor<BillPayment> captor = ArgumentCaptor.forClass(BillPayment.class);
        verify(billPaymentRepository).save(captor.capture());
        final BillPayment saved = captor.getValue();

        assertEquals(user, saved.getUser());
        assertEquals(BILLER_ID, saved.getBillerId());
        assertEquals("Electricity_Dummy", saved.getBillerName(), "billerName from MDM cache");
        assertEquals("000", saved.getResponseCode());
        assertEquals("Successful", saved.getResponseReason());
        assertEquals("CC013194BAAE00044817", saved.getTxnRefId());
        assertEquals("12345037", saved.getApprovalRefNumber());
        assertEquals(FIXTURE_REQUEST_ID, saved.getRequestId());
        assertEquals("100000", saved.getRespAmount());
        assertEquals("9892506507", saved.getCustomerMobile());
        assertEquals("Cash", saved.getPaymentMode());
        assertTrue(saved.getRawRequest().contains("<billPaymentRequest>"));
        assertTrue(saved.getRawResponse().contains("<ExtBillPayResponse>"));
        assertEquals(1, saved.getInputParams().size());
        assertEquals("CustomerId", saved.getInputParams().get(0).getParamName());
        assertEquals("12345", saved.getInputParams().get(0).getParamValue());
    }

    @Test
    void save_anonymous_skipsSave() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));
        SecurityContextHolder.clearContext();

        service.makePayment(paymentRequestFromFixture());

        verify(billPaymentRepository, never()).save(any());
    }

    @Test
    void save_failure_isSwallowed_responseStillReturned() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));
        final User user = user(7L, "retailer@test.com");
        when(userRepository.findByEmail("retailer@test.com"))
                .thenReturn(Optional.of(user));
        when(billPaymentRepository.save(any()))
                .thenThrow(new RuntimeException("db down"));
        authenticateAs("retailer@test.com");

        final BillPaymentResponse response = assertDoesNotThrow(
                () -> service.makePayment(paymentRequestFromFixture()));

        assertEquals("000", response.getResponseCode(),
                "save failures must never fail a payment response (legacy try/catch)");
    }

    // --- Success SMS (gated, never throws) ----------------------------------------

    @Test
    void sms_success000_sendsExactLegacyTemplate() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        service.makePayment(paymentRequestFromFixture());

        final ArgumentCaptor<String> to = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> amount = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> billerName = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> consumerNo = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> txnRefId = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> channel = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendPaymentSuccessSms(to.capture(), amount.capture(),
                billerName.capture(), consumerNo.capture(), txnRefId.capture(), channel.capture());

        assertEquals("9892506507", to.getValue());
        assertEquals("₹1000", amount.getValue(), "RespAmount paise → ₹ (100000/100)");
        assertEquals("Bill", billerName.getValue(), "no cached biller → legacy fallback");
        assertEquals("12345", consumerNo.getValue(), "first input param = consumer no");
        assertEquals("CC013194BAAE00044817", txnRefId.getValue());
        assertEquals("Cash", channel.getValue());
    }

    @Test
    void sms_errorResponseCode_sendsNothing() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        service.makePayment(paymentRequestFromFixture());

        verify(smsService, never()).sendPaymentSuccessSms(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void sms_missingCustomerInfo_sendsNothing() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setCustomerInfo(null);

        service.makePayment(request);

        verify(smsService, never()).sendPaymentSuccessSms(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void sms_failure_isSwallowed_responseStillReturned() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));
        org.mockito.Mockito.doThrow(new RuntimeException("twilio down"))
                .when(smsService).sendPaymentSuccessSms(
                        anyString(), anyString(), anyString(), anyString(), anyString(), anyString());

        final BillPaymentResponse response = assertDoesNotThrow(
                () -> service.makePayment(paymentRequestFromFixture()));

        assertEquals("000", response.getResponseCode(),
                "SMS failures must never fail a payment (legacy try/catch)");
    }

    // --- Success-path JSON order (Jackson declaration-order pin) -------------------

    @Test
    void paymentResponse_jsonKeyOrder_matchesLegacyDeclarationOrder() throws Exception {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentResponse response = service.makePayment(paymentRequestFromFixture());

        final String json = new ObjectMapper().writeValueAsString(response);
        assertTrue(json.startsWith("{\"responseCode\":\"000\",\"responseReason\":\"Successful\","
                        + "\"txnRefId\":\"CC013194BAAE00044817\",\"requestId\":\""),
                "top-level order must be responseCode, responseReason, txnRefId, requestId… — got: "
                        + json.substring(0, Math.min(110, json.length())));
        assertTrue(json.endsWith("\"errorInfo\":null,\"vErrorRootVO\":null}"),
                "legacy trailing keys errorInfo + vErrorRootVO must both be present — " + json);
        assertFalse(json.contains("\"respBillPeriod\""),
                "legacy drops doc elements RespBillPeriod/RespDueDate/inputParams (gap report)");
        assertFalse(json.contains("\"inputParams\""));
    }

    // --- paidAmount + planDetailsType (fix 2/4, user decisions 2026-12-27) ------

    @Test
    void generate_paidAmount_overridesSelectedOptionAmount_andDropsAmountTags() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final GeneratePaymentRequest request = generateRequest();
        request.setSelectedAmountOption("Plan 2 Amount"); // would be 4900
        request.setPaidAmount("5500");

        final BillPaymentRequest paymentRequest = service.generatePaymentRequest(request);

        assertEquals(5500L, paymentRequest.getAmountInfo().getAmount(),
                "user-entered amount must win over the selected option");
        assertNull(paymentRequest.getAmountInfo().getAmountTags(),
                "user amount carries no named option tags");
    }

    @Test
    void generate_paidAmount_nonNumeric_throwsExact400Message() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.of(
                cachedBiller("MANDATORY")));

        final GeneratePaymentRequest request = generateRequest();
        request.setPaidAmount("50.50");

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.generatePaymentRequest(request));
        assertEquals("paidAmount must be a whole number (paise): 50.50", ex.getMessage());
    }

    @Test
    void payment_paidAmount_overridesAmountInfo_paidAmountOffWire_planDetailsForwarded() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setPaidAmount("12345");
        final BillPaymentRequest.PlanDetails planType =
                new BillPaymentRequest.PlanDetails();
        planType.setId("303");
        planType.setType("RECOMMENDED");
        request.setPlanDetailsType(planType);

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<amount>12345</amount>"),
                "paidAmount must drive the charged amount, got: " + xml);
        assertFalse(xml.contains("paidAmount"),
                "paidAmount is JSON-only — never marshalled to BillAvenue");
        assertFalse(xml.contains("planDetailsType"),
                "planDetailsType is the JSON key — only its value is forwarded");
        // remediation guide §6/§8 (2026-12-30): the selected plan is
        // preserved on the wire, in the doc's own nesting/case (Val&Pay!F3)
        assertTrue(xml.contains("<planDetails><Id>303</Id><type>RECOMMENDED</type></planDetails>"),
                "planDetailsType must be forwarded as <planDetails> — " + xml);
    }

    @Test
    void payment_withoutPlan_neverMarshalsPlanDetails_byteIdenticalToLegacy() {
        // the absent case stays byte-pinned: no plan in the body → no
        // <planDetails> element at all (NON_NULL), so legacy captures hold
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        service.makePayment(paymentRequestFromFixture());

        assertFalse(capturedRequestXml().contains("<planDetails>"),
                "no plan supplied → the element must stay off the wire");
    }

    @Test
    void payment_paidAmount_nonNumeric_rejectedBeforeAnyUpstreamCall() {
        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setPaidAmount("abc");

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.makePayment(request));
        assertEquals("paidAmount must be a whole number (paise): abc", ex.getMessage());
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void payment_paidAmount_createsAmountInfoWhenMissing_currencyDefaultApplies() {
        when(billerInfoRepository.findById(BILLER_ID)).thenReturn(Optional.empty());
        upstreamReturns(enc(SUCCESS_XML));

        final BillPaymentRequest request = paymentRequestFromFixture();
        request.setAmountInfo(null);
        request.setPaidAmount("777");

        service.makePayment(request);

        final String xml = capturedRequestXml();
        assertTrue(xml.contains("<amount>777</amount>"),
                "amount block must be created from paidAmount, got: " + xml);
        assertTrue(xml.contains("<currency>356</currency>"),
                "currency default must apply to the created block");
    }

    @Test
    void json_paidAmountAndPlanDetailsType_acceptedByRawMapper() throws Exception {
        // The @Primary bean is a raw ObjectMapper (JacksonConfig) with
        // FAIL_ON_UNKNOWN_PROPERTIES on — before this fix the user's direct-
        // payment body with planDetailsType was rejected with 400 here.
        final String body = "{\"billerId\":\"" + BILLER_ID + "\","
                + "\"paidAmount\":\"12345\","
                + "\"planDetailsType\":{\"Id\":\"303\",\"type\":\"RECOMMENDED\"}}";

        final BillPaymentRequest request =
                new ObjectMapper().readValue(body, BillPaymentRequest.class);

        assertEquals("12345", request.getPaidAmount());
        assertNotNull(request.getPlanDetailsType());
        assertEquals("303", request.getPlanDetailsType().getId());
        assertEquals("RECOMMENDED", request.getPlanDetailsType().getType());

        // legacy getter-derived "id" spelling must keep working (alias)
        final BillPaymentRequest lower = new ObjectMapper().readValue(
                "{\"planDetailsType\":{\"id\":\"404\",\"type\":\"OTHER\"}}",
                BillPaymentRequest.class);
        assertEquals("404", lower.getPlanDetailsType().getId());
        assertEquals("OTHER", lower.getPlanDetailsType().getType());
    }
}
