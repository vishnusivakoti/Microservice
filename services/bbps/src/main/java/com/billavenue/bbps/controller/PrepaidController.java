package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.MnpRequest;
import com.billavenue.bbps.dto.MnpResponse;
import com.billavenue.bbps.dto.PrepaidPaymentRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationResponse;
import com.billavenue.bbps.dto.RechargePlanRequest;
import com.billavenue.bbps.dto.RechargePlanResponse;
import com.billavenue.bbps.service.PrepaidService;

/**
 * Prepaid Recharge routes (doc v2.4.1) — 1:1 port of legacy
 * {@code PrepaidController} ({@code /api/v1/billavenue/prepaid}, BEHAVIOR-MAP
 * rows 22–25).
 *
 * <p><b>⚠️ 200-on-error kept on all four routes</b> (legacy lines 37/51/66/81):
 * every handler catches {@code Exception} → HTTP 200 +
 * {@code ApiResponse.error(message, ex.getMessage())} with the exact legacy
 * strings — message and error differ (two-arg factory). Do not "fix" to 4xx.
 * (Malformed JSON still → 400 via the global handler — approved 🔧.)</p>
 */
@RestController
@RequestMapping("/api/v1/billavenue/prepaid")
public class PrepaidController {

    private static final Logger log = LoggerFactory.getLogger(PrepaidController.class);

    private final PrepaidService prepaidService;

    /**
     * @param prepaidService prepaid business logic
     */
    public PrepaidController(final PrepaidService prepaidService) {
        this.prepaidService = prepaidService;
    }

    /**
     * MNP check (doc section 2).
     *
     * @param request MNP request body
     * @return 200 {@code ApiResponse<MnpResponse>} (errors also HTTP 200)
     */
    @PostMapping("/mnp")
    public ResponseEntity<ApiResponse<MnpResponse>> checkMnp(@RequestBody final MnpRequest request) {
        log.info("API Request: POST /mnp for mobile: {}", request.getMobileNo());

        try {
            final MnpResponse response = prepaidService.checkMnp(request);
            return ResponseEntity.ok(ApiResponse.success("MNP check completed successfully", response));
        } catch (Exception e) {
            log.error("Error in MNP check", e);
            return ResponseEntity.ok(ApiResponse.error("MNP check failed", e.getMessage()));
        }
    }

    /**
     * Recharge Plan pull (doc section 3).
     *
     * @param request billerId + circle body
     * @return 200 {@code ApiResponse<RechargePlanResponse>} (errors also HTTP 200)
     */
    @PostMapping("/plans")
    public ResponseEntity<ApiResponse<RechargePlanResponse>> fetchPlans(
            @RequestBody final RechargePlanRequest request) {
        log.info("API Request: POST /plans for biller: {}, circle: {}",
                request.getBillerId(), request.getCircle());

        try {
            final RechargePlanResponse response = prepaidService.fetchPlans(request);
            return ResponseEntity.ok(ApiResponse.success("Recharge plans fetched successfully", response));
        } catch (Exception e) {
            log.error("Error in fetching plans", e);
            return ResponseEntity.ok(ApiResponse.error("Failed to fetch plans", e.getMessage()));
        }
    }

    /**
     * Prepaid Recharge Validation (doc section 4).
     *
     * @param request validation body
     * @return 200 {@code ApiResponse<PrepaidRechargeValidationResponse>} (errors also HTTP 200)
     */
    @PostMapping("/validate")
    public ResponseEntity<ApiResponse<PrepaidRechargeValidationResponse>> validateRecharge(
            @RequestBody final PrepaidRechargeValidationRequest request) {
        log.info("API Request: POST /validate for biller: {}, amount: {}",
                request.getBillerId(), request.getRechargeAmount());

        try {
            final PrepaidRechargeValidationResponse response = prepaidService.validateRecharge(request);
            return ResponseEntity.ok(
                    ApiResponse.success("Recharge validation completed successfully", response));
        } catch (Exception e) {
            log.error("Error in recharge validation", e);
            return ResponseEntity.ok(ApiResponse.error("Failed to validate recharge", e.getMessage()));
        }
    }

    /**
     * Local prepaid payment-request builder (no CU call — legacy line 70).
     *
     * @param request prepaid inputs
     * @return 200 {@code ApiResponse<BillPaymentRequest>} (errors also HTTP 200)
     */
    @PostMapping("/payment-request")
    public ResponseEntity<ApiResponse<BillPaymentRequest>> generatePrepaidPaymentRequest(
            @RequestBody final PrepaidPaymentRequest request) {
        log.info("API Request: POST /payment-request for biller: {}, mobile: {}",
                request.getBillerId(), request.getMobileNumber());

        try {
            final BillPaymentRequest paymentRequest =
                    prepaidService.generatePrepaidPaymentRequest(request);
            return ResponseEntity.ok(
                    ApiResponse.success("Payment request generated successfully", paymentRequest));
        } catch (Exception e) {
            log.error("Error generating payment request", e);
            return ResponseEntity.ok(
                    ApiResponse.error("Failed to generate payment request", e.getMessage()));
        }
    }
}
