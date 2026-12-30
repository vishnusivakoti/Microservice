package com.billavenue.bbps.service;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillAvenueApiResponse;
import com.billavenue.bbps.dto.BillerCategoryResponse;
import com.billavenue.bbps.dto.BillerDetail;
import com.billavenue.bbps.dto.BillerInfoRequest;
import com.billavenue.bbps.dto.BillerInfoResponse;
import com.billavenue.bbps.dto.BillerSummary;
import com.billavenue.bbps.entity.BillerCategory;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.BillerInputParam;
import com.billavenue.bbps.entity.BillerPaymentChannel;
import com.billavenue.bbps.entity.BillerPaymentMode;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillerCategoryRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Biller Info / MDM — 1:1 port of the legacy service (read the legacy source
 * in full before changing anything here):
 *
 * <ul>
 *   <li>{@code getBillerInfo}: DB cache first (raw XML re-parsed), upstream MDM
 *       call on miss — <b>GET never writes to the cache</b> (legacy comment:
 *       "DO NOT save to database - only GET for checking").</li>
 *   <li>{@code addBillerInfo}: duplicate guard, upstream MDM call, responseCode
 *       000 check, full entity-graph save incl. raw XML.</li>
 *   <li>Upstream envelope: encrypt (AES-128-CBC/MD5-key/fixed-IV → hex),
 *       POST raw hex body as text/plain to
 *       {@code {base}{billerInfo}?accessCode&requestId&ver=1.0&instituteId},
 *       response = hex or XML-wrapped hex, decrypt, JAXB-parse.</li>
 * </ul>
 *
 * <p>Internal-only difference (no API impact): {@code getAllBillers} carries
 * {@code @Transactional(readOnly = true)} because the rewrite runs with
 * {@code open-in-view=false} — the response bytes are identical.</p>
 */
@Service
public class BillerInfoService {

    private static final Logger log = LoggerFactory.getLogger(BillerInfoService.class);

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final BillerInfoRepository billerInfoRepository;
    private final BillerCategoryRepository billerCategoryRepository;
    private final ObjectMapper objectMapper;

    /**
     * @param config            BillAvenue endpoints/credentials
     * @param encryptionService envelope crypto
     * @param requestIdGenerator 35-char request id generator
     * @param restTemplate      upstream client (300 s read timeout)
     * @param billerInfoRepository biller cache
     * @param billerCategoryRepository category reference list (V7 — add-biller
     *        category resolution, user decision 2026-12-27)
     * @param objectMapper      raw mapper (JSON columns for additional info)
     */
    public BillerInfoService(final BillAvenueConfig config,
                             final EncryptionService encryptionService,
                             final RequestIdGenerator requestIdGenerator,
                             final RestTemplate restTemplate,
                             final BillerInfoRepository billerInfoRepository,
                             final BillerCategoryRepository billerCategoryRepository,
                             final ObjectMapper objectMapper) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.billerInfoRepository = billerInfoRepository;
        this.billerCategoryRepository = billerCategoryRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Fetches biller information from the database cache or BillAvenue MDM.
     *
     * @param billerId 14-char biller id
     * @return parsed biller info response
     * @throws BillAvenueException on cache-parse or upstream failures (exact
     *         legacy messages)
     */
    public BillerInfoResponse getBillerInfo(final String billerId) {
        log.info("=== Starting Biller Info Request for Biller ID: {} ===", billerId);

        // Check database cache first
        Optional<BillerInfo> cachedBiller = billerInfoRepository.findByBillerId(billerId);
        if (cachedBiller.isPresent()) {
            log.info("Biller info found in database cache for billerId: {}", billerId);
            return convertEntityToResponse(cachedBiller.get());
        }

        log.info("Biller info not in cache, fetching from BillAvenue API...");

        try {
            String decryptedResponse = callBillerInfoUpstream(billerId);

            BillerInfoResponse billerInfoResponse = convertFromXml(decryptedResponse);
            log.info("=== Biller Info Request completed successfully. Response Code: {} ===",
                    billerInfoResponse.getResponseCode());

            // DO NOT save to database - only GET for checking (legacy behavior)
            return billerInfoResponse;

        } catch (RestClientException e) {
            log.error("REST API call failed", e);
            throw new BillAvenueException("Failed to communicate with BillAvenue: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error in getBillerInfo", e);
            throw new BillAvenueException("Failed to fetch biller info: " + e.getMessage());
        }
    }

    /**
     * Resolves a biller's master data for a <b>payment-critical</b> decision,
     * refreshing and persisting it when the cache has no row (remediation
     * guide §2/P0 — one refresh path shared by GET, onboarding and payment
     * preparation).
     *
     * <p>Why this exists: {@link #getBillerInfo} pulls the MDM but never
     * saves it, while the payment path only ever read the {@code biller_info}
     * table. A biller that was never added therefore reached payment with no
     * validation flag (→ {@code E136 "Bill Validation not been called"}) and
     * no {@code <interchangeFeeCCF1>} block (→ shared default fees →
     * {@code E086 "CCF1 mismatch"}) — live-reproduced on
     * {@code OU12ADDN0NAT01} and {@code STAT00001NATUM} on 2026-12-30, fixed
     * for those two by one {@code POST /biller-info/add} each.</p>
     *
     * <p>Behaviour:</p>
     * <ul>
     *   <li>cached row → returned as-is (no upstream call — the MDM quota is
     *       15 requests per Agent Institution per 24 h, doc page 11, so a
     *       refresh happens <b>only</b> on a cache miss);</li>
     *   <li>no row → {@link #addBillerInfo} pulls the MDM once and saves the
     *       full entity graph incl. {@code raw_response} and the MDM behaviour
     *       flags, then the row is re-read;</li>
     *   <li>refresh failure (quota, network, unknown biller) → logged and
     *       {@link Optional#empty()} returned, so the caller keeps its legacy
     *       fallback instead of failing the request outright.</li>
     * </ul>
     *
     * @param billerId 14-char biller id
     * @return the cached or freshly persisted row, or empty when the MDM
     *         could not supply it either
     */
    public Optional<BillerInfo> resolveAndPersist(final String billerId) {
        final Optional<BillerInfo> cached = billerInfoRepository.findByBillerId(billerId);
        if (cached.isPresent()) {
            return cached;
        }

        log.info("Biller {} is not cached — refreshing master data from the MDM "
                + "before the payment proceeds", billerId);
        try {
            addBillerInfo(billerId);
        } catch (final Exception e) {
            log.warn("MDM refresh failed for biller {} — continuing without "
                    + "master data: {}", billerId, e.getMessage());
        }
        return billerInfoRepository.findByBillerId(billerId);
    }

    /**
     * Adds a biller by fetching its info from BillAvenue and caching it.
     *
     * @param billerId 14-char biller id
     * @return summary of the stored biller
     * @throws BillAvenueException on duplicates, upstream or response errors
     *         (exact legacy messages)
     */
    public BillerSummary addBillerInfo(final String billerId) {
        log.info("Adding biller info for billerId: {}", billerId);

        Optional<BillerInfo> existingBiller = billerInfoRepository.findByBillerId(billerId);
        if (existingBiller.isPresent()) {
            throw new BillAvenueException("Biller already exists with ID: " + billerId);
        }

        try {
            String decryptedResponse = callBillerInfoUpstream(billerId);

            BillerInfoResponse billerInfoResponse = convertFromXml(decryptedResponse);

            // Check response code
            if (!"000".equals(billerInfoResponse.getResponseCode())) {
                String errorMsg = "Failed to add biller. Response code: " + billerInfoResponse.getResponseCode();
                if (billerInfoResponse.getErrorInfo() != null
                        && billerInfoResponse.getErrorInfo().getError() != null
                        && !billerInfoResponse.getErrorInfo().getError().isEmpty()) {
                    errorMsg += " - " + billerInfoResponse.getErrorInfo().getError().get(0).getErrorMessage();
                }
                throw new BillAvenueException(errorMsg);
            }

            // Resolve the category BEFORE saving (user decision 2026-12-27:
            // MDM value wins → keyword fallback → "Uncategorized"; unknown
            // MDM categories are appended to biller_categories).
            final BillerInfoResponse.Biller biller =
                    (billerInfoResponse.getBiller() != null && !billerInfoResponse.getBiller().isEmpty())
                            ? billerInfoResponse.getBiller().get(0) : null;
            final String resolvedCategory = biller != null ? resolveCategory(biller) : null;

            // Save to database
            saveBillerInfoToDatabase(billerInfoResponse, decryptedResponse, resolvedCategory);

            // Return summary
            if (biller != null) {
                return new BillerSummary(
                        biller.getBillerId(),
                        biller.getBillerName(),
                        resolvedCategory);
            }

            throw new BillAvenueException("Failed to add biller: No biller data in response");

        } catch (BillAvenueException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error adding biller info", e);
            throw new BillAvenueException("Failed to add biller: " + e.getMessage());
        }
    }

    /**
     * Deletes every cached biller.
     */
    public void deleteAllBillerInfo() {
        log.info("Deleting all biller info from database");
        billerInfoRepository.deleteAll();
        log.info("All biller info deleted successfully");
    }

    /**
     * Deletes one cached biller.
     *
     * @param billerId biller id
     * @throws BillAvenueException when not cached
     */
    public void deleteBillerById(final String billerId) {
        log.info("Deleting biller info for billerId: {}", billerId);

        Optional<BillerInfo> biller = billerInfoRepository.findByBillerId(billerId);
        if (biller.isEmpty()) {
            throw new BillAvenueException("Biller not found with ID: " + billerId);
        }

        billerInfoRepository.delete(biller.get());
        log.info("Biller info deleted successfully for billerId: {}", billerId);
    }

    /**
     * Lists all cached billers as summaries.
     *
     * @return summaries incl. input parameters
     */
    @Transactional(readOnly = true)
    public List<BillerSummary> getAllBillers() {
        log.info("Fetching all billers from database");

        List<BillerInfo> billers = billerInfoRepository.findAll();

        return billers.stream()
                .map(biller -> {
                    List<BillerSummary.InputParam> inputParams = new ArrayList<>();
                    if (biller.getBillerInputParams() != null) {
                        inputParams = biller.getBillerInputParams().stream()
                                .map(param -> new BillerSummary.InputParam(
                                        param.getParamName(),
                                        param.getDataType(),
                                        "true".equalsIgnoreCase(param.getIsOptional()),
                                        parseInteger(param.getMinLength()),
                                        parseInteger(param.getMaxLength())))
                                .toList();
                    }

                    return new BillerSummary(
                            biller.getBillerId(),
                            biller.getBillerName(),
                            biller.getBillerCategory(),
                            inputParams);
                })
                .toList();
    }

    /**
     * Encrypts, posts and decrypts one MDM call — shared by GET and add flows
     * (legacy duplicated this block; extracted with identical behavior).
     *
     * @param billerId biller id to request
     * @return decrypted response XML
     */
    private String callBillerInfoUpstream(final String billerId) {
        BillerInfoRequest request = new BillerInfoRequest(billerId);
        String xmlRequest = convertToXml(request);
        log.info("XML Request created:\n{}", xmlRequest);

        String encryptedRequest = encryptionService.encrypt(
                xmlRequest,
                config.getWorkingKey(),
                config.getIv());
        log.info("Request encrypted successfully. Encrypted length: {}", encryptedRequest.length());

        String requestId = requestIdGenerator.generate();
        log.info("Generated Request ID: {}", requestId);

        String url = config.getBaseUrl() + config.getEndpoints().getBillerInfo()
                + "?accessCode=" + config.getAccessCode()
                + "&requestId=" + requestId
                + "&ver=1.0"
                + "&instituteId=" + config.getInstituteId();
        log.info("API URL: {}", url);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_PLAIN);

        HttpEntity<String> entity = new HttpEntity<>(encryptedRequest, headers);

        log.info("Sending POST request to BillAvenue with encRequest as raw body...");
        ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);

        log.info("Response received. Status: {}", response.getStatusCode());

        String responseBody = response.getBody();
        if (responseBody == null || responseBody.isEmpty()) {
            throw new BillAvenueException("Empty response received from BillAvenue");
        }

        log.info("Response body length: {}", responseBody.length());

        String encryptedData;
        if (responseBody.trim().startsWith("<")) {
            log.info("Response is XML wrapped, parsing...");
            BillAvenueApiResponse apiResponse = convertApiResponseFromXml(responseBody);

            if (apiResponse.getSuccess() == null || !apiResponse.getSuccess()) {
                throw new BillAvenueException("API error: " + apiResponse.getMessage());
            }

            encryptedData = apiResponse.getData();
        } else {
            log.info("Response is direct encrypted data");
            encryptedData = responseBody.trim();
        }

        if (encryptedData == null || encryptedData.isEmpty()) {
            throw new BillAvenueException("No encrypted data in response");
        }

        String decryptedResponse = encryptionService.decrypt(
                encryptedData.trim(),
                config.getWorkingKey(),
                config.getIv());
        log.info("Response decrypted successfully");
        log.info("Decrypted XML Response:\n{}", decryptedResponse);

        return decryptedResponse;
    }

    private String convertToXml(final BillerInfoRequest request) {
        try {
            JAXBContext context = JAXBContext.newInstance(BillerInfoRequest.class);
            Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

            StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);

            return writer.toString();

        } catch (Exception e) {
            log.error("Failed to convert request to XML", e);
            throw new RuntimeException("XML conversion failed", e);
        }
    }

    private BillerInfoResponse convertFromXml(final String xml) {
        try {
            JAXBContext context = JAXBContext.newInstance(BillerInfoResponse.class);
            Unmarshaller unmarshaller = context.createUnmarshaller();

            StringReader reader = new StringReader(xml);
            return (BillerInfoResponse) unmarshaller.unmarshal(reader);

        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }

    private BillAvenueApiResponse convertApiResponseFromXml(final String xml) {
        try {
            JAXBContext context = JAXBContext.newInstance(BillAvenueApiResponse.class);
            Unmarshaller unmarshaller = context.createUnmarshaller();

            StringReader reader = new StringReader(xml);
            return (BillAvenueApiResponse) unmarshaller.unmarshal(reader);

        } catch (Exception e) {
            log.error("Failed to parse API response XML", e);
            throw new RuntimeException("API response XML parsing failed: " + e.getMessage(), e);
        }
    }

    /**
     * Saves the full biller entity graph (children + raw XML) — legacy logic,
     * including the "Yes"→true boolean conversions and JSON columns.
     *
     * @param response          parsed response
     * @param rawXml            decrypted XML stored in {@code raw_response}
     * @param resolvedCategory  category after add-biller resolution (user
     *                          decision 2026-12-27) — replaces the raw MDM
     *                          value that used to be stored at this line
     */
    private void saveBillerInfoToDatabase(final BillerInfoResponse response, final String rawXml,
                                          final String resolvedCategory) {
        try {
            if (response.getBiller() == null || response.getBiller().isEmpty()) {
                log.warn("No biller data to save");
                return;
            }

            BillerInfoResponse.Biller billerData = response.getBiller().get(0);

            BillerInfo entity = new BillerInfo();
            entity.setBillerId(billerData.getBillerId());
            entity.setBillerName(billerData.getBillerName());
            entity.setBillerAliasName(billerData.getBillerAliasName());
            entity.setBillerCategory(resolvedCategory);
            entity.setBillerAdhoc(billerData.getBillerAdhoc());
            entity.setBillerCoverage(billerData.getBillerCoverage());
            entity.setBillerFetchRequirement(billerData.getBillerFetchRequiremet());
            entity.setBillerPaymentExactness(billerData.getBillerPaymentExactness());
            entity.setBillerSupportBillValidation(billerData.getBillerSupportBillValidation());
            entity.setBillerAmountOptions(billerData.getBillerAmountOptions());
            entity.setRechargeAmountInValidationRequest(billerData.getRechargeAmountInValidationRequest());
            entity.setSupportPendingStatus("Yes".equalsIgnoreCase(billerData.getSupportPendingStatus()));
            entity.setSupportDeemed("Yes".equalsIgnoreCase(billerData.getSupportDeemed()));
            entity.setBillerTimeout(billerData.getBillerTimeout());
            entity.setBillerAdditionalInfo(billerData.getBillerAdditionalInfo());
            entity.setPlanMdmRequirement(billerData.getPlanMdmRequirement());
            entity.setBillerResponseType(billerData.getBillerResponseType());
            entity.setBillerStatus(billerData.getBillerStatus());
            entity.setRawResponse(rawXml);

            if (billerData.getBillerInputParams() != null
                    && billerData.getBillerInputParams().getParamInfo() != null) {
                List<BillerInputParam> inputParams = new ArrayList<>();
                for (BillerInfoResponse.ParamInfo param : billerData.getBillerInputParams().getParamInfo()) {
                    BillerInputParam inputParam = new BillerInputParam();
                    inputParam.setBillerInfo(entity);
                    inputParam.setParamName(param.getParamName());
                    inputParam.setDataType(param.getDataType());
                    inputParam.setIsOptional(param.getIsOptional());
                    inputParam.setMinLength(param.getMinLength());
                    inputParam.setMaxLength(param.getMaxLength());
                    inputParam.setVisibility(param.getVisibility());
                    inputParams.add(inputParam);
                }
                entity.setBillerInputParams(inputParams);
            }

            if (billerData.getBillerPaymentModes() != null
                    && billerData.getBillerPaymentModes().getPaymentModeInfo() != null) {
                List<BillerPaymentMode> paymentModes = new ArrayList<>();
                for (BillerInfoResponse.PaymentModeInfo mode : billerData.getBillerPaymentModes().getPaymentModeInfo()) {
                    BillerPaymentMode paymentMode = new BillerPaymentMode();
                    paymentMode.setBillerInfo(entity);
                    paymentMode.setPaymentModeName(mode.getPaymentMode());
                    paymentMode.setMinAmount(mode.getMinAmount());
                    paymentMode.setMaxAmount(mode.getMaxAmount());
                    paymentModes.add(paymentMode);
                }
                entity.setBillerPaymentModes(paymentModes);
            }

            if (billerData.getBillerPaymentChannels() != null
                    && billerData.getBillerPaymentChannels().getPaymentChannelInfo() != null) {
                List<BillerPaymentChannel> paymentChannels = new ArrayList<>();
                for (BillerInfoResponse.PaymentChannelInfo channel
                        : billerData.getBillerPaymentChannels().getPaymentChannelInfo()) {
                    BillerPaymentChannel paymentChannel = new BillerPaymentChannel();
                    paymentChannel.setBillerInfo(entity);
                    paymentChannel.setPaymentChannelName(channel.getPaymentChannelName());
                    paymentChannel.setMinAmount(channel.getMinAmount());
                    paymentChannel.setMaxAmount(channel.getMaxAmount());
                    paymentChannels.add(paymentChannel);
                }
                entity.setBillerPaymentChannels(paymentChannels);
            }

            if (billerData.getBillerAdditionalInfoPayment() != null) {
                entity.setBillerAdditionalInfoPayment(
                        objectMapper.writeValueAsString(billerData.getBillerAdditionalInfoPayment()));
            }

            if (billerData.getPlanAdditionalInfo() != null) {
                entity.setPlanAdditionalInfo(
                        objectMapper.writeValueAsString(billerData.getPlanAdditionalInfo()));
            }

            billerInfoRepository.save(entity);
            log.info("Biller info saved to database for billerId: {}", billerData.getBillerId());
        } catch (Exception e) {
            log.error("Failed to save biller info to database", e);
        }
    }

    private BillerInfoResponse convertEntityToResponse(final BillerInfo entity) {
        try {
            return convertFromXml(entity.getRawResponse());
        } catch (Exception e) {
            log.error("Failed to convert cached entity to response", e);
            throw new BillAvenueException("Failed to load cached biller info");
        }
    }

    /**
     * Lists the bill-category reference rows in frontend display order
     * (additive {@code GET /biller-categories} — user decision 2026-12-27;
     * legacy has no categories endpoint).
     *
     * @return category names in V7 seed order
     */
    @Transactional(readOnly = true)
    public List<BillerCategoryResponse> getCategories() {
        log.info("Fetching bill categories from reference table");

        return billerCategoryRepository.findAllByOrderBySortOrderAsc().stream()
                .map(row -> new BillerCategoryResponse(row.getCategoryName()))
                .toList();
    }

    /**
     * Lists all cached billers incl. the four MDM behavior flags the frontend
     * needs (additive {@code GET /biller-info/full} — user decision
     * 2026-12-27). {@code GET /biller-info/all} is untouched and stays
     * byte-identical to legacy.
     *
     * @return detail rows for every cached biller (same order as {@code /all})
     */
    @Transactional(readOnly = true)
    public List<BillerDetail> getAllBillersFull() {
        log.info("Fetching all billers (full) from database");

        return billerInfoRepository.findAll().stream()
                .map(biller -> {
                    final BillerDetail detail = new BillerDetail();
                    detail.setBillerId(biller.getBillerId());
                    detail.setBillerName(biller.getBillerName());
                    detail.setBillerCategory(biller.getBillerCategory());
                    detail.setBillerAdhoc(biller.getBillerAdhoc());
                    detail.setBillerPaymentExactness(biller.getBillerPaymentExactness());
                    detail.setBillerFetchRequiremet(biller.getBillerFetchRequirement());
                    detail.setBillerSupportBillValidation(biller.getBillerSupportBillValidation());

                    final List<BillerSummary.InputParam> inputParams = new ArrayList<>();
                    if (biller.getBillerInputParams() != null) {
                        biller.getBillerInputParams().stream()
                                .forEach(param -> inputParams.add(new BillerSummary.InputParam(
                                        param.getParamName(),
                                        param.getDataType(),
                                        "true".equalsIgnoreCase(param.getIsOptional()),
                                        parseInteger(param.getMinLength()),
                                        parseInteger(param.getMaxLength()))));
                    }
                    detail.setInputParams(inputParams);
                    return detail;
                })
                .toList();
    }

    /**
     * Resolves the category stored for a newly added biller (user decision
     * 2026-12-27 — "seed 28 + MDM-wins + keyword fallback"):
     *
     * <ol>
     *   <li>MDM's {@code billerCategory} wins — a case-insensitive exact
     *       match returns the canonical seeded spelling so the frontend grid
     *       groups billers under one card;</li>
     *   <li>an unknown-but-nonblank MDM value is kept (trimmed) and appended
     *       to {@code biller_categories} — the list grows with MDM reality;</li>
     *   <li>a blank MDM value falls back to a keyword match of the biller
     *       name/alias against the known categories (longest name first, so
     *       {@code LPG Gas} beats {@code Gas});</li>
     *   <li>still nothing → {@code "Uncategorized"} (its own grid card instead
     *       of an invisible null-category biller).</li>
     * </ol>
     *
     * @param billerData MDM biller block
     * @return the category to store (never blank)
     */
    private String resolveCategory(final BillerInfoResponse.Biller billerData) {
        final String raw = billerData.getBillerCategory() != null
                ? billerData.getBillerCategory().trim() : "";
        final List<BillerCategory> known = billerCategoryRepository.findAllByOrderBySortOrderAsc();

        if (!raw.isEmpty()) {
            for (final BillerCategory category : known) {
                if (category.getCategoryName().equalsIgnoreCase(raw)) {
                    return category.getCategoryName();
                }
            }
            // Unknown MDM category — keep it and grow the reference list.
            ensureCategory(raw, known);
            return raw;
        }

        // Blank MDM category — keyword-match name + alias (longest first).
        final String haystack =
                ((billerData.getBillerName() != null ? billerData.getBillerName() : "")
                        + " " + (billerData.getBillerAliasName() != null
                                ? billerData.getBillerAliasName() : ""))
                .toLowerCase();
        String best = null;
        for (final BillerCategory category : known) {
            final String name = category.getCategoryName();
            if (haystack.contains(name.toLowerCase())
                    && (best == null || name.length() > best.length())) {
                best = name;
            }
        }
        if (best != null) {
            return best;
        }
        ensureCategory("Uncategorized", known);
        return "Uncategorized";
    }

    /**
     * Appends a category that is not in the reference list yet — no-op when
     * it already exists (case-insensitive check; the unique constraint is the
     * concurrent-insert backstop).
     *
     * @param categoryName category to ensure
     * @param known        current reference rows (avoids a re-query)
     */
    private void ensureCategory(final String categoryName, final List<BillerCategory> known) {
        for (final BillerCategory category : known) {
            if (category.getCategoryName().equalsIgnoreCase(categoryName)) {
                return;
            }
        }
        if (billerCategoryRepository.findByCategoryNameIgnoreCase(categoryName).isPresent()) {
            return;
        }
        final BillerCategory row = new BillerCategory();
        row.setCategoryName(categoryName);
        row.setSortOrder(known.size() + 1);
        try {
            billerCategoryRepository.save(row);
            log.info("Added new bill category: {}", categoryName);
        } catch (final org.springframework.dao.DataIntegrityViolationException e) {
            // a concurrent add inserted the same category first — already there
            log.info("Category already inserted concurrently: {}", categoryName);
        }
    }

    private Integer parseInteger(final String value) {
        try {
            return value != null ? Integer.parseInt(value) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
