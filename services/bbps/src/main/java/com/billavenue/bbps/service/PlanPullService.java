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
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillAvenueApiResponse;
import com.billavenue.bbps.dto.PlanPullRequest;
import com.billavenue.bbps.dto.PlanPullResponse;
import com.billavenue.bbps.exception.BillAvenueException;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Plan Pull — 1:1 port of the legacy {@code PlanPullService} (doc BBPS
 * v2.8.5 3279–3554; read the legacy source in full before changing anything
 * here).
 *
 * <p>This route uses the <b>Biller-Info wire style</b>, not the form style:</p>
 *
 * <ul>
 *   <li>URL <b>with query string</b> {@code ?accessCode=…&requestId=…&
 *       ver=1.0&instituteId=…} (legacy lines 54–58 — order pinned), body =
 *       <b>raw encrypted string</b> with {@code Content-Type: text/plain}
 *       (legacy lines 62–65);</li>
 *   <li><b>single attempt</b>; {@code response.getBody().trim()} with
 *       <b>no null check</b> (legacy line 70 — a null body NPEs and is
 *       wrapped exactly like legacy);</li>
 *   <li><b>{@code <ApiResponse>} unwrap kept</b>: a body starting with
 *       {@code <} is parsed as {@link BillAvenueApiResponse} and a
 *       {@code success=false} wrapper throws {@code "API error: …"}
 *       (legacy lines 75–83) — unlike txn-status/complaints, legacy DOES
 *       unwrap here;</li>
 *   <li><b>error sniffing kept verbatim</b> (legacy lines 98–114): if the
 *       decrypted body contains {@code <billerInfoResponse>} (a legacy
 *       copy-paste bug — plan pull never returns that tag; replicated for
 *       byte-compat) <b>or</b> {@code <errorInfo>}, it extracts the FIRST
 *       {@code <errorCode>}/{@code <errorMessage>} pair by substring and
 *       throws {@code "BillAvenue Error [CODE]: message"} (or
 *       {@code "BillAvenue returned error response"} when no code) — so a
 *       {@code P004 No Data found!} failure (doc 3475–3484) never reaches
 *       the DTO;</li>
 *   <li>single {@code catch (Exception)} → {@code "Failed to fetch plan
 *       details: …"} (legacy line 123). The controller has <b>no</b>
 *       try/catch, so the handler maps it to <b>HTTP 400</b> +
 *       {@code ApiResponse.error(message)} (message == error).</li>
 * </ul>
 *
 * <p>No local validation — doc 3521–3524: billerId only, "Can be multiple
 * ids".</p>
 */
@Service
public class PlanPullService {

    private static final Logger log = LoggerFactory.getLogger(PlanPullService.class);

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
    public PlanPullService(final BillAvenueConfig config,
                           final EncryptionService encryptionService,
                           final RequestIdGenerator requestIdGenerator,
                           final RestTemplate restTemplate) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
    }

    /**
     * Pulls current/updated plans for one or more billers.
     *
     * @param request payload with 1..n biller ids
     * @return parsed {@code planDetailsResponse}
     * @throws BillAvenueException on any failure (exact legacy message,
     *         legacy line 123); note the billerId-size log is OUTSIDE the
     *         try (legacy line 38) so a null list NPEs unwrapped
     */
    public PlanPullResponse getPlanDetails(final PlanPullRequest request) {

        // legacy line 38 — outside the try block (NPE is not wrapped)
        log.info("=== Starting Plan Pull for {} biller(s) ===",
                request.getBillerId().size());

        try {
            final String xmlRequest = convertToXml(request);
            log.info("XML Request created:\n{}", xmlRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());
            log.info("Request encrypted successfully. Length: {}",
                    encryptedRequest.length());

            final String requestId = requestIdGenerator.generate();

            // Build URL with query parameters (like Biller Info API)
            final String url = config.getBaseUrl() + config.getEndpoints().getPlanPull()
                    + "?accessCode=" + config.getAccessCode()
                    + "&requestId=" + requestId
                    + "&ver=1.0"
                    + "&instituteId=" + config.getInstituteId();
            log.info("API URL: {}", url);

            // Send encrypted request as raw body (like Biller Info API)
            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.TEXT_PLAIN);

            final HttpEntity<String> entity = new HttpEntity<>(encryptedRequest, headers);

            log.info("Sending POST request to BillAvenue with encRequest as raw body...");
            final ResponseEntity<String> response =
                    restTemplate.postForEntity(url, entity, String.class);

            // legacy line 70 — no null check (NPE replicates)
            final String responseBody = response.getBody().trim();
            log.info("Response body length: {}", responseBody.length());

            // Check if response is XML wrapped or direct encrypted data
            final String encryptedData;
            if (responseBody.startsWith("<")) {
                log.info("Response is XML wrapped, parsing...");
                final BillAvenueApiResponse apiResponse =
                        convertApiResponseFromXml(responseBody);

                if (apiResponse.getSuccess() == null || !apiResponse.getSuccess()) {
                    throw new BillAvenueException("API error: " + apiResponse.getMessage());
                }

                encryptedData = apiResponse.getData();
            } else {
                log.info("Response is direct encrypted data");
                encryptedData = responseBody;
            }

            final String decryptedResponse = encryptionService.decrypt(
                    encryptedData.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("XML Response:\n{}", decryptedResponse);

            // Check if it's an error response (legacy lines 98–114, verbatim
            // — including the <billerInfoResponse> copy-paste bug)
            if (decryptedResponse.contains("<billerInfoResponse>")
                    || decryptedResponse.contains("<errorInfo>")) {
                log.error("Received error response from BillAvenue: {}",
                        decryptedResponse);

                if (decryptedResponse.contains("<errorCode>")) {
                    final String errorCode = decryptedResponse.substring(
                            decryptedResponse.indexOf("<errorCode>") + 11,
                            decryptedResponse.indexOf("</errorCode>"));
                    final String errorMessage = decryptedResponse.substring(
                            decryptedResponse.indexOf("<errorMessage>") + 14,
                            decryptedResponse.indexOf("</errorMessage>"));
                    throw new BillAvenueException(
                            "BillAvenue Error [" + errorCode + "]: " + errorMessage);
                }
                throw new BillAvenueException("BillAvenue returned error response");
            }

            final PlanPullResponse planResponse = convertFromXml(decryptedResponse);
            log.info("=== Plan Pull completed. Response Code: {} ===",
                    planResponse.getResponseCode());

            return planResponse;

        } catch (Exception e) {
            log.error("Error in getPlanDetails", e);
            throw new BillAvenueException("Failed to fetch plan details: " + e.getMessage());
        }
    }

    private String convertToXml(final PlanPullRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(PlanPullRequest.class);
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

    private PlanPullResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(PlanPullResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();

            final StringReader reader = new StringReader(xml);
            return (PlanPullResponse) unmarshaller.unmarshal(reader);
        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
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
            throw new RuntimeException("API response XML parsing failed: " + e.getMessage(), e);
        }
    }
}
