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
import com.billavenue.bbps.dto.DepositEnquiryRequest;
import com.billavenue.bbps.dto.DepositEnquiryResponse;
import com.billavenue.bbps.exception.BillAvenueException;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Deposit Enquiry — fetches an agent's deposit ledger from BillAvenue
 * (doc BBPS v2.8.5 3766–3926; read the doc section in full before changing
 * anything here).
 *
 * <p><b>No legacy implementation exists</b> (grep across BBPS_UPDATED found
 * zero {@code enquireDeposit} code), so this is a doc-only, additive route.
 * Wire style follows the {@code /billpay/} family (bill-payment legacy
 * lines 68–84, bill-validation legacy lines 60–73 — both of which are also
 * form-bodied with <b>no query string</b>):</p>
 *
 * <ul>
 *   <li>marshal → AES → <b>form-urlencoded</b> POST
 *       ({@code accessCode, encRequest, requestId, ver=1.0, instituteId})
 *       to {@code {base}{depositEnquiry}} — {@code ver=1.0} per the billpay
 *       family (only complaints use 2.0);</li>
 *   <li><b>single attempt</b>; empty body → {@code "Empty response
 *       received"} re-wrapped by the single catch (bill-payment legacy
 *       lines 89–91 pattern);</li>
 *   <li><b>direct decrypt</b> of {@code body.trim()} — no
 *       {@code <ApiResponse>} unwrap (bill-payment/bill-validation style;
 *       plan-pull's unwrap is the exception, not the rule);</li>
 *   <li>exceptions wrapped as {@code "Failed to fetch deposit details: …"}
 *       — the controller has <b>no try/catch</b>, so the global handler maps
 *       them to <b>HTTP 400</b> + {@code ApiResponse.error(msg)} (message ==
 *       error) per user decision 2026-12-27.</li>
 * </ul>
 *
 * <p>No local validation — CU enforces doc rules (3822 DR/CR,
 * 3829–3861 date formats, 3796–3800 id shapes).</p>
 */
@Service
public class DepositEnquiryService {

    private static final Logger log = LoggerFactory.getLogger(DepositEnquiryService.class);

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;

    /**
     * @param config             BillAvenue endpoints/credentials
     * @param encryptionService  envelope crypto
     * @param requestIdGenerator 35-char request id generator
     * @param restTemplate       upstream client (300 s read timeout)
     */
    public DepositEnquiryService(final BillAvenueConfig config,
                                 final EncryptionService encryptionService,
                                 final RequestIdGenerator requestIdGenerator,
                                 final RestTemplate restTemplate) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
    }

    /**
     * Fetches the deposit ledger for the requested agents/date range.
     *
     * @param request enquiry payload (fromDate/toDate/transType/agents or
     *                transactionId/requestId)
     * @return parsed {@code DepositEnquiryResponse}
     * @throws BillAvenueException on any failure (message prefix fixed above)
     */
    public DepositEnquiryResponse fetchDepositDetails(final DepositEnquiryRequest request) {

        log.info("=== Starting Deposit Enquiry for {} agent(s) ===",
                request.getAgents() != null ? request.getAgents().size() : 0);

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

            final String url = config.getBaseUrl() + config.getEndpoints().getDepositEnquiry();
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
                // thrown INSIDE the try → single catch re-wraps with the prefix
                // (bill-payment legacy lines 89–91)
                throw new BillAvenueException("Empty response received");
            }

            log.info("Response body length: {}", responseBody.length());

            // Direct decrypt — no <ApiResponse> unwrap (billpay family style)
            final String decryptedResponse = encryptionService.decrypt(
                    responseBody.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Response decrypted successfully");
            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final DepositEnquiryResponse depositResponse = convertFromXml(decryptedResponse);
            log.info("=== Deposit Enquiry completed. Response Code: {} ===",
                    depositResponse.getResponseCode());

            return depositResponse;

        } catch (Exception e) {
            log.error("Error in fetchDepositDetails", e);
            throw new BillAvenueException("Failed to fetch deposit details: " + e.getMessage());
        }
    }

    private String convertToXml(final DepositEnquiryRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(DepositEnquiryRequest.class);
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

    private DepositEnquiryResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(DepositEnquiryResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            final StringReader reader = new StringReader(xml);
            return (DepositEnquiryResponse) unmarshaller.unmarshal(reader);
        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }
}
