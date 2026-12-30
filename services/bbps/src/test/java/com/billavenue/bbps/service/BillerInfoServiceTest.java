package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillerCategoryResponse;
import com.billavenue.bbps.dto.BillerDetail;
import com.billavenue.bbps.dto.BillerInfoResponse;
import com.billavenue.bbps.dto.BillerSummary;
import com.billavenue.bbps.entity.BillerCategory;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.BillerInputParam;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillerCategoryRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Unit tests for {@link BillerInfoService} — legacy behavior branches with a
 * mocked upstream (no network, no DB). Exact legacy message strings are pinned.
 */
@ExtendWith(MockitoExtension.class)
class BillerInfoServiceTest {

    private static final String BILLER_ID = "OTME00005XXZ43";

    private static final String OK_XML = """
            <billerInfoResponse>
                <responseCode>000</responseCode>
                <biller>
                    <billerId>OTME00005XXZ43</billerId>
                    <billerAliasName>Airtel</billerAliasName>
                    <billerName>AIRTEL</billerName>
                    <billerCategory>Mobile Prepaid</billerCategory>
                    <billerAdhoc>true</billerAdhoc>
                    <billerCoverage>Ind</billerCoverage>
                    <billerFetchRequiremet>NOT_SUPPORTED</billerFetchRequiremet>
                    <billerPaymentExactness>Exact</billerPaymentExactness>
                    <billerSupportBillValidation>OPTIONAL</billerSupportBillValidation>
                    <supportPendingStatus>Yes</supportPendingStatus>
                    <supportDeemed>No</supportDeemed>
                    <billerStatus>ACTIVE</billerStatus>
                    <billerInputParams>
                        <paramInfo>
                            <paramName>Mobile Number</paramName>
                            <dataType>NUMERIC</dataType>
                            <isOptional>false</isOptional>
                            <minLength>10</minLength>
                            <maxLength>10</maxLength>
                            <visibility>Y</visibility>
                        </paramInfo>
                        <paramInfo>
                            <paramName>Operator</paramName>
                            <dataType>ALPHABET</dataType>
                            <isOptional>true</isOptional>
                            <visibility>Y</visibility>
                        </paramInfo>
                    </billerInputParams>
                    <billerPaymentModes>
                        <paymentModeInfo>
                            <paymentMode>Internet Banking</paymentMode>
                            <minAmount>1</minAmount>
                            <maxAmount>100000</maxAmount>
                        </paymentModeInfo>
                    </billerPaymentModes>
                    <billerPaymentChannels>
                        <paymentChannelInfo>
                            <paymentChannelName>UPI</paymentChannelName>
                            <minAmount>1</minAmount>
                            <maxAmount>100000</maxAmount>
                        </paymentChannelInfo>
                    </billerPaymentChannels>
                </biller>
            </billerInfoResponse>
            """;

    private static final String ERROR_XML = """
            <billerInfoResponse>
                <responseCode>401</responseCode>
                <errorInfo>
                    <error>
                        <errorCode>401</errorCode>
                        <errorMessage>Invalid biller id</errorMessage>
                    </error>
                </errorInfo>
            </billerInfoResponse>
            """;

    private static final String NO_BILLER_XML =
            "<billerInfoResponse><responseCode>000</responseCode></billerInfoResponse>";

    private static final String API_ERROR_XML = """
            <ApiResponse><success>false</success><message>Down for maintenance</message>\
            <errorCode>E001</errorCode></ApiResponse>
            """;

    @Mock
    private BillerInfoRepository repository;

    @Mock
    private BillerCategoryRepository categoryRepository;

    @Mock
    private RestTemplate restTemplate;

    private EncryptionService encryptionService;
    private BillAvenueConfig config;
    private BillerInfoService service;

    @BeforeEach
    void setUp() {
        encryptionService = new EncryptionService();
        config = new BillAvenueConfig();
        config.setWorkingKey("TESTWORKINGKEY01");
        config.setIv("0123456789abcdef");
        config.setAccessCode("TESTACCESSCODE0001");
        config.setInstituteId("TESTINSTITUTE01");
        config.setBaseUrl("http://localhost:9");
        service = new BillerInfoService(config, encryptionService, new RequestIdGenerator(),
                restTemplate, repository, categoryRepository, new ObjectMapper());
    }

    private String enc(final String xml) {
        return encryptionService.encrypt(xml, config.getWorkingKey(), config.getIv());
    }

    private void upstreamReturns(final String body) {
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(body));
    }

    // --- resolveAndPersist (remediation guide §2/P0, 2026-12-30) ---------------

    @Test
    void resolveAndPersist_cacheHit_returnsRow_andNeverCallsUpstream() {
        final BillerInfo cached = new BillerInfo();
        cached.setBillerId(BILLER_ID);
        when(repository.findByBillerId(BILLER_ID))
                .thenReturn(java.util.Optional.of(cached));

        final java.util.Optional<BillerInfo> result = service.resolveAndPersist(BILLER_ID);

        assertTrue(result.isPresent(), "a cached row must be returned as-is");
        // the MDM quota is 15 requests per institution per 24 h — a cache hit
        // must never spend one
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void resolveAndPersist_cacheMiss_refreshesFromMdm_andPersistsTheRow() {
        final BillerInfo fresh = new BillerInfo();
        fresh.setBillerId(BILLER_ID);
        // 1st read: resolve cache check (miss) · 2nd: addBillerInfo duplicate
        // check (miss) · 3rd: re-read after the refresh persisted the row
        when(repository.findByBillerId(BILLER_ID))
                .thenReturn(java.util.Optional.empty())
                .thenReturn(java.util.Optional.empty())
                .thenReturn(java.util.Optional.of(fresh));
        upstreamReturns(enc(OK_XML));

        final java.util.Optional<BillerInfo> result = service.resolveAndPersist(BILLER_ID);

        assertTrue(result.isPresent(),
                "the row pulled from the MDM must be persisted and returned");
        verify(repository).save(any(BillerInfo.class));
        verify(restTemplate).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void resolveAndPersist_mdmUnavailable_returnsEmpty_insteadOfFailing() {
        when(repository.findByBillerId(BILLER_ID))
                .thenReturn(java.util.Optional.empty())
                .thenReturn(java.util.Optional.empty());
        upstreamReturns(API_ERROR_XML);

        final java.util.Optional<BillerInfo> result = service.resolveAndPersist(BILLER_ID);

        assertTrue(result.isEmpty(),
                "a failed refresh must degrade to empty, not throw — the caller "
                        + "keeps its legacy fallback and the MDM quota is not "
                        + "retried in a loop");
    }

    // --- GET /biller-info/{id} ----------------------------------------------

    @Test
    void getBillerInfo_cacheHit_parsesRawXml_andNeverCallsUpstream() {
        BillerInfo cached = new BillerInfo();
        cached.setBillerId(BILLER_ID);
        cached.setRawResponse(OK_XML);
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.of(cached));

        BillerInfoResponse response = service.getBillerInfo(BILLER_ID);

        assertEquals("000", response.getResponseCode());
        assertEquals("AIRTEL", response.getBiller().get(0).getBillerName());
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void getBillerInfo_cacheMiss_callsUpstream_andDoesNOTcache() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(enc(OK_XML));

        BillerInfoResponse response = service.getBillerInfo(BILLER_ID);

        assertEquals("000", response.getResponseCode());
        // Legacy rule: GET never writes to the cache.
        verify(repository, never()).save(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void getBillerInfo_cacheMiss_sendsLegacyWireShape() throws Exception {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(enc(OK_XML));

        service.getBillerInfo(BILLER_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<HttpEntity<String>> bodyCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), bodyCaptor.capture(),
                eq(String.class));

        // URL: {base}{billerInfo}?accessCode=..&requestId=<35>&ver=1.0&instituteId=..
        String url = urlCaptor.getValue();
        assertTrue(url.startsWith(config.getBaseUrl() + config.getEndpoints().getBillerInfo()
                        + "?accessCode=" + config.getAccessCode() + "&requestId="),
                "legacy URL shape expected, got: " + url);
        assertTrue(url.endsWith("&ver=1.0&instituteId=" + config.getInstituteId()),
                "legacy URL tail expected, got: " + url);

        // Body: raw hex of <billerInfoRequest>…, content type text/plain
        HttpEntity<String> entity = bodyCaptor.getValue();
        assertEquals("text/plain", entity.getHeaders().getContentType().toString());
        assertEquals(
                "<billerInfoRequest><billerId>" + BILLER_ID + "</billerId></billerInfoRequest>",
                encryptionService.decrypt(entity.getBody(), config.getWorkingKey(),
                        config.getIv()));
    }

    @Test
    void getBillerInfo_upstreamConnectionFailure_wrapsExactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new ResourceAccessException("read timed out"));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getBillerInfo(BILLER_ID));
        assertEquals("Failed to communicate with BillAvenue: read timed out", ex.getMessage());
    }

    @Test
    void getBillerInfo_emptyBody_wrapsExactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns("");

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getBillerInfo(BILLER_ID));
        assertEquals("Failed to fetch biller info: Empty response received from BillAvenue",
                ex.getMessage());
    }

    @Test
    void getBillerInfo_xmlWrappedApiError_wrapsExactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(API_ERROR_XML);

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.getBillerInfo(BILLER_ID));
        assertEquals("Failed to fetch biller info: API error: Down for maintenance",
                ex.getMessage());
    }

    @Test
    void getBillerInfo_xmlWrappedSuccess_decryptsInnerData() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns("<ApiResponse><success>true</success><data>" + enc(OK_XML)
                + "</data></ApiResponse>");

        BillerInfoResponse response = service.getBillerInfo(BILLER_ID);

        assertEquals("000", response.getResponseCode());
        assertEquals("AIRTEL", response.getBiller().get(0).getBillerName());
    }

    // --- POST /biller-info/add ----------------------------------------------

    @Test
    void addBillerInfo_duplicateId_exactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID))
                .thenReturn(java.util.Optional.of(new BillerInfo()));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.addBillerInfo(BILLER_ID));
        assertEquals("Biller already exists with ID: " + BILLER_ID, ex.getMessage());
        verify(restTemplate, never()).postForEntity(anyString(), any(), eq(String.class));
    }

    @Test
    void addBillerInfo_nonZeroResponseCode_exactLegacyMessageWithFirstError() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(enc(ERROR_XML));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.addBillerInfo(BILLER_ID));
        assertEquals("Failed to add biller. Response code: 401 - Invalid biller id",
                ex.getMessage());
        verify(repository, never()).save(any());
    }

    @Test
    void addBillerInfo_success_savesFullGraph_andReturnsSummary() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(enc(OK_XML));

        BillerSummary summary = service.addBillerInfo(BILLER_ID);

        assertEquals(BILLER_ID, summary.getBillerId());
        assertEquals("AIRTEL", summary.getBillerName());
        assertEquals("Mobile Prepaid", summary.getBillerCategory());

        ArgumentCaptor<BillerInfo> captor = ArgumentCaptor.forClass(BillerInfo.class);
        verify(repository).save(captor.capture());
        BillerInfo saved = captor.getValue();
        assertEquals(OK_XML, saved.getRawResponse());
        assertEquals(Boolean.TRUE, saved.getSupportPendingStatus());
        assertEquals(Boolean.FALSE, saved.getSupportDeemed());
        assertEquals(2, saved.getBillerInputParams().size());
        assertEquals("Mobile Number", saved.getBillerInputParams().get(0).getParamName());
        assertEquals(1, saved.getBillerPaymentModes().size());
        assertEquals("Internet Banking",
                saved.getBillerPaymentModes().get(0).getPaymentModeName());
        assertEquals(1, saved.getBillerPaymentChannels().size());
        assertEquals("UPI", saved.getBillerPaymentChannels().get(0).getPaymentChannelName());
    }

    @Test
    void addBillerInfo_zeroCodeButNoBiller_exactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        upstreamReturns(enc(NO_BILLER_XML));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.addBillerInfo(BILLER_ID));
        assertEquals("Failed to add biller: No biller data in response", ex.getMessage());
    }

    @Test
    void addBillerInfo_upstreamFailure_wrapsExactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(new ResourceAccessException("connect refused"));

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.addBillerInfo(BILLER_ID));
        assertEquals("Failed to add biller: connect refused", ex.getMessage());
    }

    // --- DELETE routes ------------------------------------------------------

    @Test
    void deleteAllBillerInfo_delegatesToRepository() {
        service.deleteAllBillerInfo();
        verify(repository).deleteAll();
    }

    @Test
    void deleteBillerById_missing_exactLegacyMessage() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());

        BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.deleteBillerById(BILLER_ID));
        assertEquals("Biller not found with ID: " + BILLER_ID, ex.getMessage());
        verify(repository, never()).delete(any());
    }

    @Test
    void deleteBillerById_found_deletesEntity() {
        BillerInfo entity = new BillerInfo();
        entity.setBillerId(BILLER_ID);
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.of(entity));

        service.deleteBillerById(BILLER_ID);

        verify(repository).delete(entity);
    }

    // --- GET /biller-info/all -----------------------------------------------

    @Test
    void getAllBillers_mapsChildrenAndParsesLengths() {
        BillerInfo one = new BillerInfo();
        one.setBillerId("AAAA00000AAAAA");
        one.setBillerName("Bill One");
        one.setBillerCategory("Electricity");
        BillerInputParam p1 = new BillerInputParam();
        p1.setParamName("Consumer Number");
        p1.setDataType("NUMERIC");
        p1.setIsOptional("true");
        p1.setMinLength("10");
        p1.setMaxLength("12");
        BillerInputParam p2 = new BillerInputParam();
        p2.setParamName("Region");
        p2.setDataType("ALPHABET");
        p2.setIsOptional("FALSE");
        p2.setMinLength("not-a-number");   // parseInteger -> null branch
        one.setBillerInputParams(List.of(p1, p2));

        BillerInfo two = new BillerInfo();
        two.setBillerId("BBBB00000BBBBB");
        two.setBillerName("Bill Two");
        two.setBillerCategory("Water");
        two.setBillerInputParams(null);    // null children -> empty list branch

        when(repository.findAll()).thenReturn(List.of(one, two));

        List<BillerSummary> summaries = service.getAllBillers();

        assertEquals(2, summaries.size());
        BillerSummary s1 = summaries.get(0);
        assertEquals("Bill One", s1.getBillerName());
        assertEquals(2, s1.getInputParams().size());
        assertEquals(Boolean.TRUE, s1.getInputParams().get(0).getIsOptional());
        assertEquals(10, s1.getInputParams().get(0).getMinLength());
        assertEquals(12, s1.getInputParams().get(0).getMaxLength());
        assertEquals(Boolean.FALSE, s1.getInputParams().get(1).getIsOptional());
        assertNull(s1.getInputParams().get(1).getMinLength(), "invalid int -> null");

        BillerSummary s2 = summaries.get(1);
        assertEquals("Bill Two", s2.getBillerName());
        assertTrue(s2.getInputParams().isEmpty(), "null children -> empty list");
    }

    // --- category resolution + additive list routes (fix 1, 2026-12-27) --------

    private BillerCategory cat(final String name, final int sortOrder) {
        final BillerCategory category = new BillerCategory();
        category.setCategoryName(name);
        category.setSortOrder(sortOrder);
        return category;
    }

    private static final List<BillerCategory> SEEDED =
            List.of(catStatic("Mobile Prepaid", 20), catStatic("Electricity", 9));

    private static BillerCategory catStatic(final String name, final int sortOrder) {
        final BillerCategory category = new BillerCategory();
        category.setCategoryName(name);
        category.setSortOrder(sortOrder);
        return category;
    }

    @Test
    void addBillerInfo_knownMdmCategory_canonicalSpelling_noReferenceInsert() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(categoryRepository.findAllByOrderBySortOrderAsc()).thenReturn(SEEDED);
        upstreamReturns(enc(OK_XML)); // billerCategory = "Mobile Prepaid"

        BillerSummary summary = service.addBillerInfo(BILLER_ID);

        assertEquals("Mobile Prepaid", summary.getBillerCategory());
        // known category → canonical row returned, reference list untouched
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void addBillerInfo_unknownMdmCategory_appendedToReferenceList() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(categoryRepository.findAllByOrderBySortOrderAsc()).thenReturn(SEEDED);
        upstreamReturns(enc(OK_XML.replace("<billerCategory>Mobile Prepaid</billerCategory>",
                "<billerCategory>Water Purifier</billerCategory>")));

        BillerSummary summary = service.addBillerInfo(BILLER_ID);

        assertEquals("Water Purifier", summary.getBillerCategory(),
                "unknown MDM category is kept verbatim");
        // and grown into the reference list at the next sort position
        final ArgumentCaptor<BillerCategory> captor =
                ArgumentCaptor.forClass(BillerCategory.class);
        verify(categoryRepository).save(captor.capture());
        assertEquals("Water Purifier", captor.getValue().getCategoryName());
        assertEquals(3, captor.getValue().getSortOrder());
    }

    @Test
    void addBillerInfo_blankMdmCategory_keywordFallbackOnNameAndAlias() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(categoryRepository.findAllByOrderBySortOrderAsc()).thenReturn(SEEDED);
        upstreamReturns(enc(OK_XML
                .replace("<billerCategory>Mobile Prepaid</billerCategory>",
                        "<billerCategory></billerCategory>")
                .replace("<billerName>AIRTEL</billerName>",
                        "<billerName>Tata Power Electricity</billerName>")));

        BillerSummary summary = service.addBillerInfo(BILLER_ID);

        assertEquals("Electricity", summary.getBillerCategory(),
                "name/alias keyword match against the seeded list");
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void addBillerInfo_blankMdmCategory_noKeywordMatch_uncategorized() {
        when(repository.findByBillerId(BILLER_ID)).thenReturn(java.util.Optional.empty());
        when(categoryRepository.findAllByOrderBySortOrderAsc()).thenReturn(SEEDED);
        upstreamReturns(enc(OK_XML.replace("<billerCategory>Mobile Prepaid</billerCategory>",
                "<billerCategory></billerCategory>"))); // names AIRTEL/Airtel — no match

        BillerSummary summary = service.addBillerInfo(BILLER_ID);

        assertEquals("Uncategorized", summary.getBillerCategory(),
                "unmatched biller gets its own grid card instead of vanishing");
        final ArgumentCaptor<BillerCategory> captor =
                ArgumentCaptor.forClass(BillerCategory.class);
        verify(categoryRepository).save(captor.capture());
        assertEquals("Uncategorized", captor.getValue().getCategoryName());
    }

    @Test
    void getCategories_mapsRowsInDisplayOrder() {
        when(categoryRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(cat("Electricity", 9), cat("Mobile Prepaid", 20)));

        List<BillerCategoryResponse> categories = service.getCategories();

        assertEquals(2, categories.size());
        assertEquals("Electricity", categories.get(0).getCategoryName());
        assertEquals("Mobile Prepaid", categories.get(1).getCategoryName());
    }

    @Test
    void getAllBillersFull_mapsTheFourBehaviorFlags() {
        final BillerInfo entity = new BillerInfo();
        entity.setBillerId(BILLER_ID);
        entity.setBillerName("AIRTEL");
        entity.setBillerCategory("Mobile Prepaid");
        entity.setBillerAdhoc("true");
        entity.setBillerPaymentExactness("Exact and above");
        entity.setBillerFetchRequirement("MANDATORY");
        entity.setBillerSupportBillValidation("NOT_SUPPORTED");
        when(repository.findAll()).thenReturn(List.of(entity));

        List<BillerDetail> details = service.getAllBillersFull();

        assertEquals(1, details.size());
        final BillerDetail detail = details.get(0);
        assertEquals(BILLER_ID, detail.getBillerId());
        assertEquals("AIRTEL", detail.getBillerName());
        assertEquals("Mobile Prepaid", detail.getBillerCategory());
        assertEquals("true", detail.getBillerAdhoc());
        assertEquals("Exact and above", detail.getBillerPaymentExactness());
        assertEquals("MANDATORY", detail.getBillerFetchRequiremet());
        assertEquals("NOT_SUPPORTED", detail.getBillerSupportBillValidation());
        assertTrue(detail.getInputParams().isEmpty());
    }
}
