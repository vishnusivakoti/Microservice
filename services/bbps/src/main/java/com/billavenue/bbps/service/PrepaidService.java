package com.billavenue.bbps.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.MnpRequest;
import com.billavenue.bbps.dto.MnpResponse;
import com.billavenue.bbps.dto.PrepaidPaymentRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationResponse;
import com.billavenue.bbps.dto.RechargePlanRequest;
import com.billavenue.bbps.dto.RechargePlanResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Prepaid Recharge services (doc v2.4.1 sections 2–4) — strict 1:1 port of
 * legacy {@code com.OneIndiaPay.Service.PrepaidService}.
 *
 * <p>All three upstream calls use the doc's <b>JSON</b> endpoint variants
 * (legacy {@code PrepaidService.java:57/120/183}) with the form-urlencoded
 * envelope in the BODY (fields {@code accessCode, encRequest, requestId,
 * ver=1.0, instituteId} — no query string): the request DTO is serialized
 * with the injected raw mapper, AES-encrypted, and the response is either
 * plain JSON (sniffed by a leading {@code {}) or the direct decrypt.
 * Single attempt; empty body → {@code Empty response received}; the single
 * catch re-wraps everything with the legacy prefixes.</p>
 *
 * <p>{@link #generatePrepaidPaymentRequest} is a LOCAL builder (no CU call)
 * with two documented 🔧 deviations from legacy literals: agentId →
 * {@code config.getAgentId()} (P1, same env value) and device ip/mac →
 * {@code config.getDefaultDeviceIp()/Mac()} (P2).</p>
 */
@Service
public class PrepaidService {

    private static final Logger log = LoggerFactory.getLogger(PrepaidService.class);

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    /**
     * @param config               BillAvenue endpoints/credentials/device defaults
     * @param encryptionService    envelope crypto
     * @param requestIdGenerator   35-char request id generator
     * @param restTemplate         upstream client (300 s read timeout)
     * @param objectMapper         raw mapper (JSON parity)
     */
    public PrepaidService(final BillAvenueConfig config,
                          final EncryptionService encryptionService,
                          final RequestIdGenerator requestIdGenerator,
                          final RestTemplate restTemplate,
                          final ObjectMapper objectMapper) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Mobile Number Port check (doc section 2) — legacy line 41.
     *
     * @param request MNP request (CorporateNo/MobileNo/SystemReferenceNo/APIChecksum)
     * @return parsed {@link MnpResponse}
     * @throws BillAvenueException {@code Failed to check MNP: …} (legacy line 99)
     */
    public MnpResponse checkMnp(final MnpRequest request) {
        log.info("=== Starting MNP Check for Mobile: {} ===", request.getMobileNo());

        try {
            final String jsonRequest = objectMapper.writeValueAsString(request);
            log.info("JSON Request: {}", jsonRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    jsonRequest, config.getWorkingKey(), config.getIv());

            final String requestId = requestIdGenerator.generate();
            log.info("Generated Request ID: {}", requestId);

            final String url = config.getBaseUrl() + config.getEndpoints().getMnp();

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

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            final String jsonResponse;
            if (responseBody.trim().startsWith("{")) {
                log.info("Response is plain JSON (not encrypted)");
                jsonResponse = responseBody.trim();
            } else {
                jsonResponse = encryptionService.decrypt(
                        responseBody.trim(), config.getWorkingKey(), config.getIv());
            }

            log.info("Response JSON: {}", jsonResponse);

            final MnpResponse mnpResponse = objectMapper.readValue(jsonResponse, MnpResponse.class);
            log.info("=== MNP Check completed ===");

            return mnpResponse;

        } catch (Exception e) {
            log.error("Error in checkMnp", e);
            throw new BillAvenueException("Failed to check MNP: " + e.getMessage());
        }
    }

    /**
     * Recharge Plan pull (doc section 3) — legacy line 103.
     *
     * @param request billerId + circle
     * @return parsed {@link RechargePlanResponse} (amounts in INR)
     * @throws BillAvenueException {@code Failed to fetch plans: …} (legacy line 162)
     */
    public RechargePlanResponse fetchPlans(final RechargePlanRequest request) {
        log.info("=== Fetching Recharge Plans for Biller: {}, Circle: {} ===",
                request.getBillerId(), request.getCircle());

        try {
            final String jsonRequest = objectMapper.writeValueAsString(request);
            log.info("JSON Request: {}", jsonRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    jsonRequest, config.getWorkingKey(), config.getIv());

            final String requestId = requestIdGenerator.generate();
            log.info("Generated Request ID: {}", requestId);

            final String url = config.getBaseUrl() + config.getEndpoints().getRechargePlans();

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

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            final String jsonResponse;
            if (responseBody.trim().startsWith("{")) {
                log.info("Response is plain JSON (not encrypted)");
                jsonResponse = responseBody.trim();
            } else {
                jsonResponse = encryptionService.decrypt(
                        responseBody.trim(), config.getWorkingKey(), config.getIv());
            }

            log.info("Response JSON: {}", jsonResponse);

            final RechargePlanResponse planResponse =
                    objectMapper.readValue(jsonResponse, RechargePlanResponse.class);
            log.info("=== Recharge Plans fetched successfully ===");

            return planResponse;

        } catch (Exception e) {
            log.error("Error in fetchPlans", e);
            throw new BillAvenueException("Failed to fetch plans: " + e.getMessage());
        }
    }

    /**
     * Prepaid Recharge Validation (doc section 4) — legacy line 166.
     *
     * @param request agentId/billerId/rechargeAmount(RUPEES)/inputParam/isSpecial
     * @return parsed {@link PrepaidRechargeValidationResponse}
     * @throws BillAvenueException {@code Failed to validate recharge: …} (legacy line 225)
     */
    public PrepaidRechargeValidationResponse validateRecharge(
            final PrepaidRechargeValidationRequest request) {
        log.info("=== Validating Prepaid Recharge for Biller: {}, Amount: {} ===",
                request.getBillerId(), request.getRechargeAmount());

        try {
            final String jsonRequest = objectMapper.writeValueAsString(request);
            log.info("JSON Request: {}", jsonRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    jsonRequest, config.getWorkingKey(), config.getIv());

            final String requestId = requestIdGenerator.generate();
            log.info("Generated Request ID: {}", requestId);

            final String url = config.getBaseUrl() + config.getEndpoints().getPrepaidValidation();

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

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            final String jsonResponse;
            if (responseBody.trim().startsWith("{")) {
                log.info("Response is plain JSON (not encrypted)");
                jsonResponse = responseBody.trim();
            } else {
                jsonResponse = encryptionService.decrypt(
                        responseBody.trim(), config.getWorkingKey(), config.getIv());
            }

            log.info("Response JSON: {}", jsonResponse);

            final PrepaidRechargeValidationResponse validationResponse =
                    objectMapper.readValue(jsonResponse, PrepaidRechargeValidationResponse.class);
            log.info("=== Prepaid Recharge Validation completed ===");

            return validationResponse;

        } catch (Exception e) {
            log.error("Error in validateRecharge", e);
            throw new BillAvenueException("Failed to validate recharge: " + e.getMessage());
        }
    }

    /**
     * Builds a prepaid {@link BillPaymentRequest} locally — no CU call,
     * legacy line 229 (byte-for-byte legacy behavior except P1/P2 config
     * substitutions).
     *
     * <p>Legacy quirks kept: {@code billerAdhoc=true}, {@code CCF1="0"},
     * empty amountTags, paymentRefId = 32-char UUID <b>only when a circle is
     * passed</b> (null otherwise), input order Mobile Number → Circle →
     * Location → Id, paymentMode Cash / quickPay N / splitPay N,
     * paymentInfo Remarks/Received, and {@code Long.parseLong(amount)} that
     * throws on a non-numeric value (the controller turns that into its
     * 200-on-error response).</p>
     *
     * <p>Additive superset (2026-12-28): when the body carries
     * {@code inputParams.input}, that list is used <b>instead of</b> the
     * fixed set (client-wins) — DTH/prepaid-meter params such as
     * {@code CustomerId} cannot be expressed by the legacy fields and the
     * CU answers {@code E135} without them; absent/empty keeps the legacy
     * bytes exactly.</p>
     *
     * @param request prepaid payment inputs
     * @return the built payment request
     */
    public BillPaymentRequest generatePrepaidPaymentRequest(final PrepaidPaymentRequest request) {
        log.info("=== Generating Prepaid Payment Request ===");

        final BillPaymentRequest paymentRequest = new BillPaymentRequest();
        // P1: legacy hardcoded the agent id literal → config (same env value)
        paymentRequest.setAgentId(config.getAgentId());
        paymentRequest.setBillerId(request.getBillerId());
        paymentRequest.setBillerAdhoc(true);

        final BillPaymentRequest.AgentDeviceInfo deviceInfo = new BillPaymentRequest.AgentDeviceInfo();
        deviceInfo.setInitChannel("AGT");
        // P2: legacy literals (192.168.2.73 / 01-23-45-67-89-ab) → config
        deviceInfo.setIp(config.getDefaultDeviceIp());
        deviceInfo.setMac(config.getDefaultDeviceMac());
        paymentRequest.setAgentDeviceInfo(deviceInfo);

        final BillPaymentRequest.AmountInfo amountInfo = new BillPaymentRequest.AmountInfo();
        amountInfo.setAmount(Long.parseLong(request.getAmount()));
        amountInfo.setCurrency(356);
        amountInfo.setCustConvFee(0);
        amountInfo.setCCF1("0");
        amountInfo.setAmountTags(new ArrayList<>());
        paymentRequest.setAmountInfo(amountInfo);

        final BillPaymentRequest.CustomerInfo customerInfo = new BillPaymentRequest.CustomerInfo();
        customerInfo.setCustomerMobile(request.getCustomerMobile());
        paymentRequest.setCustomerInfo(customerInfo);

        final List<BillPaymentRequest.Input> inputs = new ArrayList<>();
        if (request.getInputParams() != null && request.getInputParams().getInput() != null
                && !request.getInputParams().getInput().isEmpty()) {
            // Additive passthrough (superset, 2026-12-28): a client-supplied
            // input list wins — DTH/prepaid-meter billers require params
            // (e.g. CustomerId) that legacy's fixed set cannot express and
            // the CU answers E135 without them. Absent/empty → legacy set.
            for (final PrepaidPaymentRequest.Input clientInput
                    : request.getInputParams().getInput()) {
                final BillPaymentRequest.Input input = new BillPaymentRequest.Input();
                input.setParamName(clientInput.getParamName());
                input.setParamValue(clientInput.getParamValue());
                inputs.add(input);
            }
        } else {
            final BillPaymentRequest.Input mobileInput = new BillPaymentRequest.Input();
            mobileInput.setParamName("Mobile Number");
            mobileInput.setParamValue(request.getMobileNumber());
            inputs.add(mobileInput);

            if (request.getCircle() != null && !request.getCircle().isEmpty()) {
                final BillPaymentRequest.Input circleInput = new BillPaymentRequest.Input();
                circleInput.setParamName("Circle");
                circleInput.setParamValue(request.getCircle());
                inputs.add(circleInput);
            }

            if (request.getLocation() != null && !request.getLocation().isEmpty()) {
                final BillPaymentRequest.Input locationInput = new BillPaymentRequest.Input();
                locationInput.setParamName("Location");
                locationInput.setParamValue(request.getLocation());
                inputs.add(locationInput);
            }

            if (request.getPlanId() != null && !request.getPlanId().isEmpty()) {
                final BillPaymentRequest.Input planInput = new BillPaymentRequest.Input();
                planInput.setParamName("Id");
                planInput.setParamValue(request.getPlanId());
                inputs.add(planInput);
            }
        }

        // legacy quirk kept: a circle yields a 32-char UUID paymentRefId
        // (unchanged position in the default path — same bytes as before)
        if (request.getCircle() != null && !request.getCircle().isEmpty()) {
            final String paymentRefId = UUID.randomUUID().toString().replace("-", "");
            paymentRequest.setPaymentRefId(paymentRefId);
            log.info("Generated Payment Ref ID: {}", paymentRefId);
        }

        final BillPaymentRequest.InputParams inputParams = new BillPaymentRequest.InputParams();
        inputParams.setInput(inputs);
        paymentRequest.setInputParams(inputParams);

        final BillPaymentRequest.PaymentMethod paymentMethod = new BillPaymentRequest.PaymentMethod();
        paymentMethod.setPaymentMode("Cash");
        paymentMethod.setQuickPay("N");
        paymentMethod.setSplitPay("N");
        paymentRequest.setPaymentMethod(paymentMethod);

        final BillPaymentRequest.PaymentInfo paymentInfo = new BillPaymentRequest.PaymentInfo();
        final List<BillPaymentRequest.Info> infoList = new ArrayList<>();
        final BillPaymentRequest.Info remarksInfo = new BillPaymentRequest.Info();
        remarksInfo.setInfoName("Remarks");
        remarksInfo.setInfoValue("Received");
        infoList.add(remarksInfo);
        paymentInfo.setInfo(infoList);
        paymentRequest.setPaymentInfo(paymentInfo);

        log.info("=== Prepaid Payment Request Generated ===");
        return paymentRequest;
    }
}
