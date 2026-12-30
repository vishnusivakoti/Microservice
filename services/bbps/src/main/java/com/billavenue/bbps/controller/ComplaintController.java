package com.billavenue.bbps.controller;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.ComplaintDispositionResponse;
import com.billavenue.bbps.dto.ComplaintRegistrationRequest;
import com.billavenue.bbps.dto.ComplaintRegistrationResponse;
import com.billavenue.bbps.dto.ComplaintTrackingRequest;
import com.billavenue.bbps.dto.ComplaintTrackingResponse;
import com.billavenue.bbps.entity.ComplaintDisposition;
import com.billavenue.bbps.repository.ComplaintDispositionRepository;
import com.billavenue.bbps.service.ComplaintService;

/**
 * Complaint endpoints under {@code /api/v1/billavenue/complaints} — routes,
 * messages and quirks byte-compatible with the legacy
 * {@code ComplaintController} (read the legacy source in full before changing
 * anything here):
 *
 * <ul>
 *   <li>{@code POST /register} → message {@code "Complaint registered
 *       successfully"};</li>
 *   <li>{@code POST /track} + {@code GET /track/{complaintId}} → message
 *       {@code "Complaint status retrieved successfully"} (the GET builds a
 *       one-field request, legacy lines 52–53);</li>
 *   <li><b>⚠️ 200-on-error</b>: every handler catches {@code Exception} and
 *       answers <b>HTTP 200</b> with
 *       {@code ApiResponse.error("Failed to register complaint" |
 *       "Failed to track complaint", ex.getMessage())} — message and error
 *       differ (two-arg factory). The frontend depends on this (BEHAVIOR-MAP
 *       rows 16–18) — do <b>not</b> "fix" it to 4xx/5xx;</li>
 *   <li>no bean validation (the CU enforces doc rules 2729–2827).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue/complaints")
public class ComplaintController {

    private static final Logger log = LoggerFactory.getLogger(ComplaintController.class);

    private final ComplaintService complaintService;
    private final ComplaintDispositionRepository complaintDispositionRepository;

    /**
     * @param complaintService            complaint business logic
     * @param complaintDispositionRepository disposition reference list (V6)
     */
    public ComplaintController(final ComplaintService complaintService,
                               final ComplaintDispositionRepository complaintDispositionRepository) {
        this.complaintService = complaintService;
        this.complaintDispositionRepository = complaintDispositionRepository;
    }

    /**
     * Registers a complaint.
     *
     * @param request registration body (no validation — CU enforces)
     * @return 200 always: success envelope, or error envelope on failure
     *         (legacy 200-on-error quirk)
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<ComplaintRegistrationResponse>> registerComplaint(
            @RequestBody final ComplaintRegistrationRequest request) {
        log.info("API Request: POST /register for txnRefId: {}", request.getTxnRefId());

        try {
            final ComplaintRegistrationResponse response =
                    complaintService.registerComplaint(request);
            return ResponseEntity.ok(
                    ApiResponse.success("Complaint registered successfully", response));
        } catch (Exception e) {
            log.error("Error registering complaint", e);
            return ResponseEntity.ok(
                    ApiResponse.error("Failed to register complaint", e.getMessage()));
        }
    }

    /**
     * Tracks a complaint by body.
     *
     * @param request tracking body ({@code complaintId})
     * @return 200 always (legacy 200-on-error quirk)
     */
    @PostMapping("/track")
    public ResponseEntity<ApiResponse<ComplaintTrackingResponse>> trackComplaint(
            @RequestBody final ComplaintTrackingRequest request) {
        log.info("API Request: POST /track for complaintId: {}", request.getComplaintId());

        try {
            final ComplaintTrackingResponse response =
                    complaintService.trackComplaint(request);
            return ResponseEntity.ok(ApiResponse.success(
                    "Complaint status retrieved successfully", response));
        } catch (Exception e) {
            log.error("Error tracking complaint", e);
            return ResponseEntity.ok(
                    ApiResponse.error("Failed to track complaint", e.getMessage()));
        }
    }

    /**
     * Tracks a complaint by path variable (legacy GET route — one-field
     * request, legacy lines 52–53).
     *
     * @param complaintId complaint id from the register response
     * @return 200 always (legacy 200-on-error quirk)
     */
    @GetMapping("/track/{complaintId}")
    public ResponseEntity<ApiResponse<ComplaintTrackingResponse>> trackComplaintByPath(
            @PathVariable final String complaintId) {
        log.info("API Request: GET /track/{}", complaintId);

        try {
            final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
            request.setComplaintId(complaintId);

            final ComplaintTrackingResponse response =
                    complaintService.trackComplaint(request);
            return ResponseEntity.ok(ApiResponse.success(
                    "Complaint status retrieved successfully", response));
        } catch (Exception e) {
            log.error("Error tracking complaint", e);
            return ResponseEntity.ok(
                    ApiResponse.error("Failed to track complaint", e.getMessage()));
        }
    }

    /**
     * Serves the BillAvenue complaint-disposition list (doc 3010–3043) so the
     * frontend no longer hardcodes it — <b>additive route</b>: legacy has no
     * such endpoint, so nothing byte-compat is affected and existing clients
     * keep working unchanged (a client that never calls it sees no
     * difference).
     *
     * <p>Doc rules honored (3011–3012): the response carries code + name +
     * parent for information; only {@code name} may ever be sent in a
     * register request. The register/track passthrough is <b>not</b>
     * validated against this list (the CU enforces it upstream — legacy
     * parity). Failures are left to the global handler (500, generic
     * message) — this is a local read, not a CU call, so the complaints
     * 200-on-error contract does not apply here.</p>
     *
     * @return 200 with the 8 dispositions in doc table order
     */
    @GetMapping("/dispositions")
    public ResponseEntity<ApiResponse<List<ComplaintDispositionResponse>>> getDispositions() {
        log.info("API Request: GET /dispositions");

        final List<ComplaintDisposition> rows =
                complaintDispositionRepository.findAllByOrderBySortOrderAsc();
        final List<ComplaintDispositionResponse> data = new ArrayList<>(rows.size());
        for (final ComplaintDisposition row : rows) {
            data.add(new ComplaintDispositionResponse(
                    row.getCode(), row.getDispositionName(), row.getParentDisposition()));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Dispositions retrieved successfully", data));
    }
}
