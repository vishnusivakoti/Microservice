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
import com.billavenue.bbps.dto.ComplaintRegistrationRequest;
import com.billavenue.bbps.dto.ComplaintRegistrationResponse;
import com.billavenue.bbps.dto.ComplaintTrackingRequest;
import com.billavenue.bbps.dto.ComplaintTrackingResponse;
import com.billavenue.bbps.entity.Complaint;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.ComplaintRepository;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Complaints — 1:1 port of the legacy {@code ComplaintService} (doc BBPS
 * v2.8.5 2698–2957; read the legacy source in full before changing anything
 * here).
 *
 * <ul>
 *   <li>Transport: marshal → AES → form-urlencoded POST
 *       ({@code accessCode, encRequest, requestId, <b>ver=2.0</b>,
 *       instituteId}) — <b>ver is 2.0</b> on both complaint routes (doc
 *       2710–2712/2896–2898: NPCI introduced new complaint APIs);</li>
 *   <li><b>single attempt</b>, <b>direct decrypt</b> of {@code body.trim()}
 *       — no access-denied retry, no {@code <ApiResponse>}/hex unwrap, no
 *       empty-body check (legacy has none of them on this route; a null body
 *       NPEs and is wrapped exactly like legacy);</li>
 *   <li>register: when the response carries a {@code complaintId} → local
 *       audit save (<b>not auth-gated</b> — legacy has no user lookup here,
 *       unlike fetch/payment) + registration SMS when the request carries
 *       {@code customerMobile}; both failures logged, never thrown;</li>
 *   <li>track: no save, no SMS;</li>
 *   <li>exceptions wrapped as {@code "Failed to register complaint: …"} /
 *       {@code "Failed to track complaint: …"} — the controller turns them
 *       into <b>HTTP 200</b> + {@code ApiResponse.error} (legacy frontend
 *       contract, BEHAVIOR-MAP rows 16–18).</li>
 * </ul>
 *
 * <p>No local validation — the CU enforces doc rules 2729–2827.</p>
 */
@Service
public class ComplaintService {

    private static final Logger log = LoggerFactory.getLogger(ComplaintService.class);

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final SmsService smsService;
    private final ComplaintRepository complaintRepository;

    /**
     * @param config              BillAvenue endpoints/credentials
     * @param encryptionService   envelope crypto
     * @param requestIdGenerator  35-char request id generator
     * @param restTemplate        upstream client (300 s read timeout)
     * @param smsService          env-gated Twilio side-channel (never throws)
     * @param complaintRepository local audit store
     */
    public ComplaintService(final BillAvenueConfig config,
                            final EncryptionService encryptionService,
                            final RequestIdGenerator requestIdGenerator,
                            final RestTemplate restTemplate,
                            final SmsService smsService,
                            final ComplaintRepository complaintRepository) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.smsService = smsService;
        this.complaintRepository = complaintRepository;
    }

    /**
     * Registers a complaint with the BillAvenue CU and mirrors legacy's
     * local save + SMS side effects.
     *
     * @param request registration payload
     * @return parsed {@code complaintRegistrationResp}
     * @throws BillAvenueException on any failure (exact legacy message,
     *         legacy line 93)
     */
    public ComplaintRegistrationResponse registerComplaint(final ComplaintRegistrationRequest request) {

        log.info("=== Starting Complaint Registration for txnRefId: {} ===",
                request.getTxnRefId());

        try {
            final String xmlRequest = convertToXml(request, ComplaintRegistrationRequest.class);
            log.info("XML Request created:\n{}", xmlRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());

            final String requestId = requestIdGenerator.generate();
            final String url = config.getBaseUrl() + config.getEndpoints().getComplaintRegister();

            final MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
            formData.add("accessCode", config.getAccessCode());
            formData.add("encRequest", encryptedRequest);
            formData.add("requestId", requestId);
            formData.add("ver", "2.0");
            formData.add("instituteId", config.getInstituteId());

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            final HttpEntity<MultiValueMap<String, String>> entity =
                    new HttpEntity<>(formData, headers);

            log.info("Sending POST request to BillAvenue...");
            final ResponseEntity<String> response =
                    restTemplate.postForEntity(url, entity, String.class);

            // Legacy: no empty-body check, no unwrap — trim + decrypt directly.
            final String decryptedResponse = encryptionService.decrypt(
                    response.getBody().trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final ComplaintRegistrationResponse regResponse =
                    convertFromXml(decryptedResponse, ComplaintRegistrationResponse.class);
            log.info("=== Complaint Registration completed. Complaint ID: {} ===",
                    regResponse.getComplaintId());

            // Local save + SMS only when the CU generated a complaint id
            // (legacy lines 84–87).
            if (regResponse.getComplaintId() != null && !regResponse.getComplaintId().isEmpty()) {
                saveComplaintToDatabase(request, regResponse);
                sendComplaintRegistrationSms(request, regResponse);
            }

            return regResponse;

        } catch (Exception e) {
            log.error("Error in registerComplaint", e);
            throw new BillAvenueException("Failed to register complaint: " + e.getMessage());
        }
    }

    /**
     * Tracks a previously registered complaint (read-only upstream call).
     *
     * @param request tracking payload ({@code complaintId})
     * @return parsed {@code complaintTrackingResp}
     * @throws BillAvenueException on any failure (exact legacy message,
     *         legacy line 144)
     */
    public ComplaintTrackingResponse trackComplaint(final ComplaintTrackingRequest request) {

        log.info("=== Starting Complaint Tracking for complaintId: {} ===",
                request.getComplaintId());

        try {
            final String xmlRequest = convertToXml(request, ComplaintTrackingRequest.class);
            log.info("XML Request created:\n{}", xmlRequest);

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());

            final String requestId = requestIdGenerator.generate();
            final String url = config.getBaseUrl() + config.getEndpoints().getComplaintTrack();

            final MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
            formData.add("accessCode", config.getAccessCode());
            formData.add("encRequest", encryptedRequest);
            formData.add("requestId", requestId);
            formData.add("ver", "2.0");
            formData.add("instituteId", config.getInstituteId());

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            final HttpEntity<MultiValueMap<String, String>> entity =
                    new HttpEntity<>(formData, headers);

            log.info("Sending POST request to BillAvenue...");
            final ResponseEntity<String> response =
                    restTemplate.postForEntity(url, entity, String.class);

            final String decryptedResponse = encryptionService.decrypt(
                    response.getBody().trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final ComplaintTrackingResponse trackResponse =
                    convertFromXml(decryptedResponse, ComplaintTrackingResponse.class);
            log.info("=== Complaint Tracking completed. Status: {} ===",
                    trackResponse.getComplaintStatus());

            return trackResponse;

        } catch (Exception e) {
            log.error("Error in trackComplaint", e);
            throw new BillAvenueException("Failed to track complaint: " + e.getMessage());
        }
    }

    private <T> String convertToXml(final T request, final Class<T> clazz) {
        try {
            final JAXBContext context = JAXBContext.newInstance(clazz);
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

    private <T> T convertFromXml(final String xml, final Class<T> clazz) {
        try {
            final JAXBContext context = JAXBContext.newInstance(clazz);
            final Unmarshaller unmarshaller = context.createUnmarshaller();

            final StringReader reader = new StringReader(xml);
            return clazz.cast(unmarshaller.unmarshal(reader));

        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }

    /**
     * Legacy SMS gate (lines 181–189): only when the request carries a
     * customer mobile; failures swallowed.
     *
     * @param request  registration payload
     * @param response CU response (carries the complaint id)
     */
    private void sendComplaintRegistrationSms(final ComplaintRegistrationRequest request,
                                              final ComplaintRegistrationResponse response) {
        try {
            if (request.getCustomerMobile() != null && !request.getCustomerMobile().isEmpty()) {
                smsService.sendComplaintRegistrationSms(
                        request.getCustomerMobile(), request.getTxnRefId(),
                        response.getComplaintId());
            }
        } catch (Exception e) {
            log.error("Failed to send complaint registration SMS", e);
        }
    }

    /**
     * Legacy audit save (lines 191–209) — <b>not auth-gated</b> (no user
     * lookup; the table has no user_id); failures swallowed.
     *
     * @param request  registration payload
     * @param response CU response (carries the complaint id)
     */
    private void saveComplaintToDatabase(final ComplaintRegistrationRequest request,
                                         final ComplaintRegistrationResponse response) {
        try {
            final Complaint complaint = new Complaint();
            complaint.setComplaintId(response.getComplaintId());
            complaint.setComplaintType(request.getComplaintType());
            complaint.setTxnRefId(request.getTxnRefId());
            complaint.setComplaintDesc(request.getComplaintDesc());
            complaint.setComplaintDisposition(request.getComplaintDisposition());
            complaint.setCustomerMobile(request.getCustomerMobile());
            complaint.setFromDate(request.getFromDate());
            complaint.setToDate(request.getToDate());
            complaint.setStatus(Complaint.ComplaintStatus.PENDING);

            complaintRepository.save(complaint);
            log.info("Complaint saved to database: {}", complaint.getComplaintId());
        } catch (Exception e) {
            log.error("Failed to save complaint to database", e);
        }
    }
}
