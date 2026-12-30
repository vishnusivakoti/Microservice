package com.billavenue.bbps.service;

import java.io.StringReader;
import java.io.StringWriter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillValidationRequest;
import com.billavenue.bbps.dto.BillValidationResponse;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.exception.BillValidationNotSupportedException;
import com.billavenue.bbps.repository.BillerInfoRepository;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Biller Validation — 1:1 port of the legacy {@code BillValidationService}
 * (doc BBPS v2.8.5 3051–3277; read the legacy source in full before changing
 * anything here).
 *
 * <ul>
 *   <li>Transport: marshal → AES → <b>form-urlencoded</b> POST
 *       ({@code accessCode, encRequest, requestId, <b>ver=1.0</b>,
 *       instituteId}) to {@code {base}{billValidation}} — no query string
 *       (legacy lines 60–73);</li>
 *   <li><b>single attempt</b>, empty-body check → {@code "Empty response
 *       received"} (legacy lines 81–83, re-wrapped by the single catch with
 *       the {@code Failed to validate bill: } prefix — legacy has NO
 *       {@code catch (BillAvenueException)} rethrow here), direct decrypt of
 *       {@code body.trim()} (no {@code <ApiResponse>}/hex unwrap on this
 *       route), parse → return;</li>
 *   <li>agentId default: legacy hardcoded the agent id literal →
 *       {@code config.getAgentId()} (same env value — byte-identical, P1
 *       pattern);</li>
 *   <li>exceptions wrapped as {@code "Failed to validate bill: …"} (legacy
 *       line 105) — the controller turns them into <b>HTTP 200</b> +
 *       {@code ApiResponse.error("Bill validation failed", …)} (BEHAVIOR-MAP
 *       row 19).</li>
 * </ul>
 *
 * <p>No local validation — the CU enforces doc rules (VE001–VE013, doc
 * 3182–3194).</p>
 */
@Service
public class BillValidationService {

    private static final Logger log = LoggerFactory.getLogger(BillValidationService.class);

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final BillerInfoRepository billerInfoRepository;
    private final ValidationLinkStore validationLinkStore;

    /**
     * @param config                BillAvenue endpoints/credentials
     * @param encryptionService     envelope crypto
     * @param requestIdGenerator    35-char request id generator
     * @param restTemplate          upstream client (300 s read timeout)
     * @param billerInfoRepository  MDM cache — support gate (user decision
     *                              2026-12-27: NOT_SUPPORTED billers are
     *                              rejected before any upstream call)
     * @param validationLinkStore   validation→payment requestId link (E136 fix,
     *                              live-proven 2026-12-28)
     */
    public BillValidationService(final BillAvenueConfig config,
                                 final EncryptionService encryptionService,
                                 final RequestIdGenerator requestIdGenerator,
                                 final RestTemplate restTemplate,
                                 final BillerInfoRepository billerInfoRepository,
                                 final ValidationLinkStore validationLinkStore) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.billerInfoRepository = billerInfoRepository;
        this.validationLinkStore = validationLinkStore;
    }

    /**
     * Validates a customer account/bill against the biller.
     *
     * @param request validation payload
     * @return parsed {@code billValidationResponse}
     * @throws BillAvenueException on any failure (exact legacy message,
     *         legacy line 105)
     * @throws BillValidationNotSupportedException when the biller is cached
     *         with {@code billerSupportBillValidation = NOT_SUPPORTED} (doc
     *         706–710) — thrown <b>before</b> the legacy try/catch so it is
     *         not re-wrapped, reaches the controller, is rethrown past the
     *         200-on-error catch, and maps to HTTP 400 via the global handler
     *         (user decision 2026-12-27). Uncached billers are never gated —
     *         the CU's VE006 fast-fail stays byte-identical.
     */
    public BillValidationResponse validateBill(final BillValidationRequest request) {

        log.info("=== Starting Bill Validation for Biller ID: {} ===", request.getBillerId());

        // Support gate (fix 3): only a CACHED biller can be gated; a cache
        // miss passes through so the upstream VE006 path stays untouched.
        billerInfoRepository.findById(request.getBillerId()).ifPresent(biller -> {
            if ("NOT_SUPPORTED".equalsIgnoreCase(biller.getBillerSupportBillValidation())) {
                log.info("Bill validation NOT supported for billerId: {} — rejecting locally",
                        request.getBillerId());
                throw new BillValidationNotSupportedException(
                        "Bill validation is not supported for biller: " + request.getBillerId());
            }
        });

        // P1: legacy hardcoded the agent id literal → config (same env value).
        if (request.getAgentId() == null || request.getAgentId().isEmpty()) {
            request.setAgentId(config.getAgentId());
        }

        try {
            final String xmlRequest = convertToXml(request);
            log.info("XML Request created:\n{}", xmlRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());
            log.info("Request encrypted successfully. Length: {}", encryptedRequest.length());

            final String requestId = requestIdGenerator.generate();
            log.info("Generated Request ID: {}", requestId);

            final String url = config.getBaseUrl() + config.getEndpoints().getBillValidation();
            log.info("API URL: {}", url);

            final MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
            formData.add("accessCode", config.getAccessCode());
            formData.add("encRequest", encryptedRequest);
            formData.add("requestId", requestId);
            formData.add("ver", "1.0");
            formData.add("instituteId", config.getInstituteId());

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            final HttpEntity<MultiValueMap<String, String>> entity =
                    new HttpEntity<>(formData, headers);

            log.info("Sending POST request to BillAvenue...");
            final ResponseEntity<String> response =
                    restTemplate.postForEntity(url, entity, String.class);

            log.info("Response received. Status: {}", response.getStatusCode());

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                // legacy line 82 — thrown INSIDE the try, so the single catch
                // re-wraps it with the prefix (no BillAvenueException rethrow)
                throw new BillAvenueException("Empty response received");
            }

            log.info("Response body length: {}", responseBody.length());

            // Legacy: no <ApiResponse>/hex unwrap on this route — trim +
            // decrypt the raw body directly.
            final String decryptedResponse = encryptionService.decrypt(
                    responseBody.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Response decrypted successfully");
            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final BillValidationResponse validationResponse =
                    convertFromXml(decryptedResponse);
            log.info("=== Bill Validation completed. Response Code: {} ===",
                    validationResponse.getResponseCode());

            // E136 link (live-proven 2026-12-28): remember the envelope id of
            // a SUCCESSFUL validation — makePayment/generate reuse it as the
            // payment requestId for validation-MANDATORY billers. Failed
            // validations are never stored (the CU would answer E136 anyway).
            if ("000".equals(validationResponse.getResponseCode())) {
                validationLinkStore.remember(
                        request.getAgentId(),
                        request.getBillerId(),
                        ValidationLinkStore.signature(
                                request.getInputParams() == null ? null
                                        : request.getInputParams().getInput(),
                                BillValidationRequest.Input::getParamName,
                                BillValidationRequest.Input::getParamValue),
                        requestId);
            }

            return validationResponse;

        } catch (Exception e) {
            log.error("Error in validateBill", e);
            throw new BillAvenueException("Failed to validate bill: " + e.getMessage());
        }
    }

    private String convertToXml(final BillValidationRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillValidationRequest.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

            final StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);
            return writer.toString();
        } catch (Exception e) {
            log.error("Failed to convert request to XML", e);
            throw new RuntimeException("XML conversion failed", e);
        }
    }

    private BillValidationResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillValidationResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            final StringReader reader = new StringReader(xml);
            return (BillValidationResponse) unmarshaller.unmarshal(reader);
        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }
}
