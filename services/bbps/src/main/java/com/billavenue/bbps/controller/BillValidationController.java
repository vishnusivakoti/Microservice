package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.BillValidationRequest;
import com.billavenue.bbps.dto.BillValidationResponse;
import com.billavenue.bbps.exception.BillValidationNotSupportedException;
import com.billavenue.bbps.service.BillValidationService;

/**
 * Biller Validation endpoint under {@code /api/v1/billavenue} — route,
 * message and quirk byte-compatible with the legacy
 * {@code BillValidationController} (read the legacy source in full before
 * changing anything here):
 *
 * <ul>
 *   <li>{@code POST /bill-validation} → message {@code "Bill validation
 *       completed successfully"};</li>
 *   <li><b>⚠️ 200-on-error</b>: catch {@code Exception} → <b>HTTP 200</b> +
 *       {@code ApiResponse.error("Bill validation failed",
 *       ex.getMessage())} — message and error differ (two-arg factory).
 *       BEHAVIOR-MAP row 19 — do <b>not</b> "fix" it to 4xx/5xx;</li>
 *   <li>no bean validation (the CU enforces doc rules, VE001–VE013).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class BillValidationController {

    private static final Logger log = LoggerFactory.getLogger(BillValidationController.class);

    private final BillValidationService billValidationService;

    /**
     * @param billValidationService validation business logic
     */
    public BillValidationController(final BillValidationService billValidationService) {
        this.billValidationService = billValidationService;
    }

    /**
     * Validates a customer account against a biller.
     *
     * @param request validation body (no validation — CU enforces)
     * @return 200 always: success envelope, or error envelope on failure
     *         (legacy 200-on-error quirk)
     */
    @PostMapping("/bill-validation")
    public ResponseEntity<ApiResponse<BillValidationResponse>> validateBill(
            @RequestBody final BillValidationRequest request) {

        log.info("API Request: POST /bill-validation for billerId: {}",
                request.getBillerId());

        try {
            final BillValidationResponse response =
                    billValidationService.validateBill(request);

            return ResponseEntity.ok(ApiResponse.success(
                    "Bill validation completed successfully", response));

        } catch (BillValidationNotSupportedException e) {
            // Fix 3 (user decision 2026-12-27): NOT_SUPPORTED is a client-
            // input error → propagate to the global handler → HTTP 400 with
            // message == error. The 200-on-error quirk below stays reserved
            // for real CU/upstream failures (BEHAVIOR-MAP row 19).
            log.info("Bill validation not supported: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Error in bill validation", e);
            return ResponseEntity.ok(ApiResponse.error(
                    "Bill validation failed", e.getMessage()));
        }
    }
}
