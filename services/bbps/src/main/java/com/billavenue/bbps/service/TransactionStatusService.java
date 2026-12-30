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
import com.billavenue.bbps.dto.TransactionStatusRequest;
import com.billavenue.bbps.dto.TransactionStatusResponse;
import com.billavenue.bbps.exception.BillAvenueException;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Transaction Status — 1:1 port of the legacy {@code TransactionStatusService}
 * (doc BBPS v2.8.5 lines 2436–2696; read the legacy source in full before
 * changing anything here).
 *
 * <ul>
 *   <li>Transport: marshal {@code transactionStatusReq} (fragment — no XML
 *       declaration, legacy line 108) → AES → form-urlencoded POST
 *       ({@code accessCode, encRequest, requestId, ver=1.0, instituteId}) to
 *       {@code {base}{transactionStatus}} — <b>no query string</b>;</li>
 *   <li><b>single attempt</b> — unlike bill-fetch/bill-payment, legacy has no
 *       access-denied retry loop here (gap reported);</li>
 *   <li>response = <b>direct decrypt</b> of the body — legacy has no
 *       {@code <ApiResponse>}-wrap/hex unwrapping on this route, so a wrapped
 *       or HTML response fails exactly like legacy (400
 *       {@code "Failed to fetch transaction status: …"});</li>
 *   <li>no audit save, no SMS, no requestId rewriting (the response carries
 *       its own identifiers) — legacy has none.</li>
 * </ul>
 *
 * <p><b>No local validation</b> (doc 2473–2533): trackType/trackValue/fromDate
 * rules are enforced by the CU itself; adding local checks would strip the
 * real upstream response and break byte-compat.</p>
 */
@Service
public class TransactionStatusService {

    private static final Logger log = LoggerFactory.getLogger(TransactionStatusService.class);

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
    public TransactionStatusService(final BillAvenueConfig config,
                                    final EncryptionService encryptionService,
                                    final RequestIdGenerator requestIdGenerator,
                                    final RestTemplate restTemplate) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
    }

    /**
     * Queries the BillAvenue CU for transaction status.
     *
     * @param request track type/value (+ optional date range)
     * @return parsed {@code transactionStatusResp}
     * @throws BillAvenueException on upstream/gateway failures (exact legacy
     *         messages — legacy lines 78 and 99)
     */
    public TransactionStatusResponse getTransactionStatus(final TransactionStatusRequest request) {

        log.info("=== Starting Transaction Status Request for trackType: {}, trackValue: {} ===",
                request.getTrackType(), request.getTrackValue());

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

            final String url = config.getBaseUrl() + config.getEndpoints().getTransactionStatus();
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
            final ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);

            log.info("Response received. Status: {}", response.getStatusCode());

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            log.info("Response body length: {}", responseBody.length());

            // Legacy decrypts the raw body directly — no <ApiResponse> unwrap,
            // no hex detection (byte-compat: a wrapped/HTML body fails exactly
            // like legacy).
            final String decryptedResponse = encryptionService.decrypt(
                    responseBody.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Response decrypted successfully");
            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final TransactionStatusResponse statusResponse = convertFromXml(decryptedResponse);
            log.info("=== Transaction Status completed. Response Code: {} ===",
                    statusResponse.getResponseCode());

            return statusResponse;

        } catch (Exception e) {
            // legacy has a SINGLE catch (Exception) here (line 97) — even its
            // own BillAvenueException("Empty response received") is re-wrapped
            // with this prefix. Do not add a BillAvenueException rethrow.
            log.error("Error in getTransactionStatus", e);
            throw new BillAvenueException("Failed to fetch transaction status: " + e.getMessage());
        }
    }

    private String convertToXml(final TransactionStatusRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(TransactionStatusRequest.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true); // no XML declaration (legacy line 108)
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

            final StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);

            return writer.toString();

        } catch (Exception e) {
            log.error("Failed to convert request to XML", e);
            throw new RuntimeException("XML conversion failed", e);
        }
    }

    private TransactionStatusResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(TransactionStatusResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();

            final StringReader reader = new StringReader(xml);
            return (TransactionStatusResponse) unmarshaller.unmarshal(reader);

        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            log.error("XML that failed to parse:\n{}", xml);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }
}
