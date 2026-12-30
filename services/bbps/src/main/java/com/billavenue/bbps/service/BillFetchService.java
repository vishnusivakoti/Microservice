package com.billavenue.bbps.service;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillAvenueApiResponse;
import com.billavenue.bbps.dto.BillFetchRequest;
import com.billavenue.bbps.dto.BillFetchResponse;
import com.billavenue.bbps.entity.BillFetch;
import com.billavenue.bbps.entity.BillFetchInputParam;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.BillerResponse;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.exception.BillFetchNotSupportedException;
import com.billavenue.bbps.repository.BillFetchRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Bill Fetch — 1:1 port of the legacy {@code BillFetchService} (read the
 * legacy source in full before changing anything here; wire behavior verified
 * against the live legacy service 2026-12-27).
 *
 * <ul>
 *   <li>Transport: encrypt XML → POST {@code application/x-www-form-urlencoded}
 *       ({@code accessCode, encRequest, requestId, ver=1.0, instituteId}) to
 *       {@code {base}{billFetch}} — <b>no query string</b> (differs from MDM);</li>
 *   <li>3× retry with a fresh requestId when BillAvenue answers with its HTML
 *       "Access Denied" page (sleeps 700 ms × attempt), then the exact legacy
 *       exception;</li>
 *   <li>response = hex or {@code <ApiResponse>}-wrapped hex → decrypt → JAXB →
 *       {@code requestId} overwritten with the local 35-char id (legacy
 *       behavior — the CU response has no requestId element);</li>
 *   <li>auth-gated audit save to {@code bill_fetch} (+ children, JSON columns),
 *       billerName from the MDM cache; save failures never fail the response.</li>
 * </ul>
 *
 * <p><b>Document-driven fixes over legacy</b> (reported to the user, all
 * evidence-backed):</p>
 * <ul>
 *   <li><b>F1</b> — legacy force-overwrote {@code initChannel} to {@code AGT}
 *       (legacy line 73). The document allows 11 channels (BBPS v2.8.5
 *       element table {@code initChannel}: MOB, INT, AGT, INTB, MOBB, POS, ATM,
 *       BNKBRNCH, BSC, KIOSK, MPOS; sample request uses MOB). Now a
 *       client-supplied valid channel is honored; anything else (incl. null)
 *       falls back to AGT — for this B2B retailer deployment AGT stays the
 *       default, so today's frontend (always sends AGT) is byte-identical.</li>
 *   <li><b>F2</b> — legacy hardcoded agentId {@code CC01CC01513515340681}
 *       (legacy line 66) → now {@code config.agentId} (same value via env,
 *       🔧 approved).</li>
 *   <li><b>F3</b> — legacy hardcoded device defaults ip {@code 192.168.2.183}
 *       / mac {@code 01-23-45-67-89-ab} (legacy lines 77/80) → config
 *       (🔧 approved; the document explicitly allows default MACs).</li>
 * </ul>
 *
 * <p><b>Deliberately NOT validated locally</b> (evidence, 2026-12-27): the CU
 * enforces every document rule itself — empty mobile → {@code E001}, wrong
 * length/non-numeric → {@code E002}, short billerId → {@code E011}, unknown
 * biller → {@code E133}, missing inputParams → {@code E136}, missing
 * customerInfo → {@code UM001}. Local checks would strip the real upstream
 * requestId from those responses and break byte-compat for nothing.</p>
 */
@Service
public class BillFetchService {

    private static final Logger log = LoggerFactory.getLogger(BillFetchService.class);

    private static final int MAX_ATTEMPTS = 3;

    /**
     * Document-accepted initChannel values (BBPS v2.8.5, {@code initChannel}
     * element table — "must be one of the following").
     */
    private static final Set<String> VALID_INIT_CHANNELS = Set.of(
            "MOB", "INT", "AGT", "INTB", "MOBB", "POS", "ATM",
            "BNKBRNCH", "BSC", "KIOSK", "MPOS");

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final BillerInfoRepository billerInfoRepository;
    private final BillFetchRepository billFetchRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    /**
     * @param config              BillAvenue endpoints/credentials/device defaults
     * @param encryptionService   envelope crypto
     * @param requestIdGenerator  35-char request id generator
     * @param restTemplate        upstream client (300 s read timeout)
     * @param billerInfoRepository MDM cache (billerName lookup)
     * @param billFetchRepository audit store
     * @param userRepository      user lookup for the auth-gated save
     * @param objectMapper        raw mapper (JSON columns)
     */
    public BillFetchService(final BillAvenueConfig config,
                            final EncryptionService encryptionService,
                            final RequestIdGenerator requestIdGenerator,
                            final RestTemplate restTemplate,
                            final BillerInfoRepository billerInfoRepository,
                            final BillFetchRepository billFetchRepository,
                            final UserRepository userRepository,
                            final ObjectMapper objectMapper) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.billerInfoRepository = billerInfoRepository;
        this.billFetchRepository = billFetchRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Fetches a bill from BillAvenue CU.
     *
     * @param request fetch request (defaults applied in place, legacy-style)
     * @return parsed bill fetch response with the local requestId set
     * @throws BillAvenueException on upstream/gateway failures (exact legacy
     *         messages)
     */
    public BillFetchResponse fetchBill(final BillFetchRequest request) {

        log.info("=== Starting Bill Fetch Request for Biller ID: {} ===", request.getBillerId());

        // Fetch biller info to get billerAdhoc and validate input params
        // (legacy reads the cache here; the stale "setting billerAdhoc" log
        // message is replicated verbatim — legacy never actually sets it).
        final Optional<BillerInfo> billerInfoOpt =
                billerInfoRepository.findById(request.getBillerId());
        if (billerInfoOpt.isEmpty()) {
            log.warn("Biller info not found for billerId: {}, setting billerAdhoc to false",
                    request.getBillerId());
        }

        // Fetch-support gate (fix 4, user decision 2026-12-27): a CACHED
        // biller with billerFetchRequirement = NOT_SUPPORTED (doc 700) never
        // reaches BillAvenue — payment-only billers go straight to
        // POST /bill-payment. Cache miss passes through so the CU's VE006
        // fast-fail path stays byte-identical. Thrown before the legacy
        // try/catch → global handler → HTTP 400, message == error (the
        // bill-fetch controller has no catch, same as every other failure).
        billerInfoOpt.ifPresent(biller -> {
            if ("NOT_SUPPORTED".equalsIgnoreCase(biller.getBillerFetchRequirement())) {
                log.info("Bill fetch NOT supported for billerId: {} — rejecting locally",
                        request.getBillerId());
                throw new BillFetchNotSupportedException(
                        "Bill fetch is not supported for biller: " + request.getBillerId());
            }
        });

        applyDefaults(request);

        try {
            final String xmlRequest = convertToXml(request);
            log.info("XML Request created:\n{}", xmlRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());
            log.info("Request encrypted successfully. Length: {}", encryptedRequest.length());

            final String url = config.getBaseUrl() + config.getEndpoints().getBillFetch();
            log.info("API URL: {}", url);

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            String requestId = null;
            ResponseEntity<String> response = null;

            // BillAvenue staging intermittently answers with an HTML "Access
            // Denied" page instead of an encrypted payload. Retry with a fresh
            // requestId before giving up (legacy MAX_ATTEMPTS=3).
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                requestId = requestIdGenerator.generate();
                log.info("Generated Request ID: {} (attempt {}/{})",
                        requestId, attempt, MAX_ATTEMPTS);

                final MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
                formData.add("accessCode", config.getAccessCode());
                formData.add("encRequest", encryptedRequest);
                formData.add("requestId", requestId);
                formData.add("ver", "1.0");
                formData.add("instituteId", config.getInstituteId());

                final HttpEntity<MultiValueMap<String, String>> entity =
                        new HttpEntity<>(formData, headers);

                log.info("Sending POST request to BillAvenue... (attempt {}/{})",
                        attempt, MAX_ATTEMPTS);
                response = restTemplate.postForEntity(url, entity, String.class);

                if (!isBillAvenueAccessDenied(response.getBody())) {
                    break;
                }

                log.warn("BillAvenue returned an HTML 'Access Denied' page (attempt {}/{})",
                        attempt, MAX_ATTEMPTS);
                if (attempt == MAX_ATTEMPTS) {
                    throw new BillAvenueException(
                            "BillAvenue gateway returned an HTML 'Access Denied' page. "
                                    + "Please retry in a few seconds.");
                }
                sleepQuietly(700L * attempt);
            }

            log.info("Response received. Status: {}", response.getStatusCode());

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            log.info("Response body length: {}", responseBody.length());
            log.debug("Response body (first 100 chars): {}",
                    responseBody.substring(0, Math.min(100, responseBody.length())));

            // Check if response is XML or direct encrypted data
            final String encryptedData;
            if (responseBody.trim().startsWith("<")) {
                log.info("Response is XML wrapped, parsing...");
                final BillAvenueApiResponse apiResponse = convertApiResponseFromXml(responseBody);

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

            log.info("Encrypted data length: {}", encryptedData.length());

            final String decryptedResponse = encryptionService.decrypt(
                    encryptedData.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Response decrypted successfully");
            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final BillFetchResponse billFetchResponse = convertFromXml(decryptedResponse);
            billFetchResponse.setRequestId(requestId);
            log.info("=== Bill Fetch completed. Response Code: {} ===",
                    billFetchResponse.getResponseCode());

            // Save bill fetch data to database (auth-gated, legacy behavior)
            saveBillFetchToDatabase(request, billFetchResponse, requestId,
                    decryptedResponse, billerInfoOpt.orElse(null));

            return billFetchResponse;

        } catch (BillAvenueException e) {
            log.error("BillAvenue error in fetchBill: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Error in fetchBill", e);
            throw new BillAvenueException("Failed to fetch bill: " + e.getMessage());
        }
    }

    /**
     * Legacy defaults (lines 64–81) with the three documented fixes F1–F3.
     *
     * @param request request mutated in place
     */
    private void applyDefaults(final BillFetchRequest request) {
        // F2: legacy hardcoded the agent id literal → config (same env value).
        if (request.getAgentId() == null || request.getAgentId().isEmpty()) {
            request.setAgentId(config.getAgentId());
        }

        if (request.getAgentDeviceInfo() == null) {
            request.setAgentDeviceInfo(new BillFetchRequest.AgentDeviceInfo());
        }

        // F1: legacy ALWAYS forced "AGT" — honor a document-valid client
        // channel instead; anything else falls back to AGT (the primary
        // channel for this B2B retailer deployment).
        final String clientChannel = request.getAgentDeviceInfo().getInitChannel();
        if (clientChannel == null || !VALID_INIT_CHANNELS.contains(clientChannel)) {
            if (clientChannel != null && !clientChannel.isEmpty()) {
                log.debug("Unknown initChannel '{}' — defaulting to AGT", clientChannel);
            }
            request.getAgentDeviceInfo().setInitChannel("AGT");
        }

        // F3: legacy literals → config (document allows default MACs).
        if (request.getAgentDeviceInfo().getIp() == null
                || request.getAgentDeviceInfo().getIp().isEmpty()) {
            request.getAgentDeviceInfo().setIp(config.getDefaultDeviceIp());
        }
        if (request.getAgentDeviceInfo().getMac() == null
                || request.getAgentDeviceInfo().getMac().isEmpty()) {
            request.getAgentDeviceInfo().setMac(config.getDefaultDeviceMac());
        }
    }

    private String convertToXml(final BillFetchRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillFetchRequest.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true); // Remove XML declaration
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

            final StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);

            return writer.toString();

        } catch (Exception e) {
            log.error("Failed to convert request to XML", e);
            throw new RuntimeException("XML conversion failed", e);
        }
    }

    private BillFetchResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillFetchResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();

            final StringReader reader = new StringReader(xml);
            return (BillFetchResponse) unmarshaller.unmarshal(reader);

        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            log.error("XML that failed to parse:\n{}", xml);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }

    private BillAvenueApiResponse convertApiResponseFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillAvenueApiResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();

            final StringReader reader = new StringReader(xml);
            return (BillAvenueApiResponse) unmarshaller.unmarshal(reader);

        } catch (Exception e) {
            log.error("Failed to parse API response XML", e);
            log.error("XML that failed to parse:\n{}", xml);
            throw new RuntimeException("API response XML parsing failed: " + e.getMessage(), e);
        }
    }

    /**
     * Detects the HTML "Unauthorized Access Detected" page that BillAvenue
     * staging sometimes returns instead of an encrypted XML payload.
     *
     * @param body raw response body
     * @return true when the body is the access-denied HTML page
     */
    private boolean isBillAvenueAccessDenied(final String body) {
        if (body == null) {
            return false;
        }
        final String trimmed = body.trim();
        if (!trimmed.startsWith("<")) {
            return false;
        }
        final String lower = trimmed.toLowerCase();
        return lower.startsWith("<!doctype html")
                || lower.startsWith("<html")
                || lower.contains("unauthorized access detected");
    }

    private void sleepQuietly(final long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Save bill fetch data to database — legacy logic (auth-gated by
     * SecurityContext, billerName from the MDM cache, amountOptions/
     * additionalInfo as JSON columns; all failures logged, never thrown).
     *
     * @param request      original request
     * @param response     parsed response
     * @param requestId    local 35-char id
     * @param rawXml       decrypted upstream XML
     * @param billerInfo   cached biller (may be null)
     */
    private void saveBillFetchToDatabase(final BillFetchRequest request,
                                         final BillFetchResponse response,
                                         final String requestId,
                                         final String rawXml,
                                         final BillerInfo billerInfo) {
        try {
            // Get current user (anonymous auth counts as "no user" — the
            // email lookup simply misses, exactly like legacy).
            final Authentication authentication =
                    SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()) {
                log.warn("No authenticated user found, skipping bill fetch save");
                return;
            }

            final String email = authentication.getName();
            final Optional<User> userOpt = userRepository.findByEmail(email);
            if (userOpt.isEmpty()) {
                log.warn("User not found for email: {}", email);
                return;
            }

            final User user = userOpt.get();

            final BillFetch billFetch = new BillFetch();
            billFetch.setUser(user);
            billFetch.setBillerId(request.getBillerId());
            billFetch.setBillerName(billerInfo != null ? billerInfo.getBillerName() : null);
            billFetch.setResponseCode(response.getResponseCode());
            billFetch.setRequestId(requestId);
            billFetch.setRawResponse(rawXml);

            // Save input params
            if (request.getInputParams() != null && request.getInputParams().getInput() != null) {
                final List<BillFetchInputParam> inputParams = new ArrayList<>();
                for (final BillFetchRequest.Input input : request.getInputParams().getInput()) {
                    final BillFetchInputParam param = new BillFetchInputParam();
                    param.setBillFetch(billFetch);
                    param.setParamName(input.getParamName());
                    param.setParamValue(input.getParamValue());
                    inputParams.add(param);
                }
                billFetch.setInputParams(inputParams);
            }

            // Save biller response
            if (response.getBillerResponse() != null) {
                final BillerResponse billerResponse = new BillerResponse();
                billerResponse.setBillFetch(billFetch);
                billerResponse.setBillAmount(response.getBillerResponse().getBillAmount());
                billerResponse.setBillNumber(response.getBillerResponse().getBillNumber());
                billerResponse.setBillDate(response.getBillerResponse().getBillDate());
                billerResponse.setBillPeriod(response.getBillerResponse().getBillPeriod());
                billerResponse.setCustomerName(response.getBillerResponse().getCustomerName());
                billerResponse.setDueDate(response.getBillerResponse().getDueDate());

                if (response.getBillerResponse().getAmountOptions() != null) {
                    billerResponse.setAmountOptions(objectMapper.writeValueAsString(
                            response.getBillerResponse().getAmountOptions()));
                }

                billFetch.setBillerResponse(billerResponse);
            }

            // Save additional info as JSON
            if (response.getAdditionalInfo() != null) {
                billFetch.setAdditionalInfo(
                        objectMapper.writeValueAsString(response.getAdditionalInfo()));
            }

            billFetchRepository.save(billFetch);
            log.info("Bill fetch data saved to database for user: {}, billerId: {}",
                    user.getEmail(), request.getBillerId());
        } catch (Exception e) {
            log.error("Failed to save bill fetch data to database", e);
        }
    }
}
