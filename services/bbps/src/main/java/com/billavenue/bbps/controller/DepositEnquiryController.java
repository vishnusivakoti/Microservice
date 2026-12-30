package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.DepositEnquiryRequest;
import com.billavenue.bbps.dto.DepositEnquiryResponse;
import com.billavenue.bbps.service.DepositEnquiryService;

/**
 * Deposit Enquiry endpoint under {@code /api/v1/billavenue} — a <b>new,
 * additive</b> route (doc BBPS v2.8.5 3766–3926; legacy has no
 * implementation, so there is no legacy controller to mirror):
 *
 * <ul>
 *   <li>{@code POST /deposit-enquiry} → message
 *       {@code "Deposit details retrieved successfully"};</li>
 *   <li><b>no try/catch</b> — service failures propagate as
 *       {@code BillAvenueException} → global handler → <b>HTTP 400</b> +
 *       {@code ApiResponse.error(msg)} (message == error). User decision
 *       2026-12-27: standard 400 contract, NOT the 200-on-error quirk
 *       (nothing depends on 200 here);</li>
 *   <li>no bean validation (CU enforces doc rules: DR/CR, date formats,
 *     id shapes).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class DepositEnquiryController {

    private static final Logger log = LoggerFactory.getLogger(DepositEnquiryController.class);

    private final DepositEnquiryService depositEnquiryService;

    /**
     * @param depositEnquiryService deposit enquiry business logic
     */
    public DepositEnquiryController(final DepositEnquiryService depositEnquiryService) {
        this.depositEnquiryService = depositEnquiryService;
    }

    /**
     * Fetches the deposit ledger for the requested agents/date range.
     *
     * @param request enquiry body (dates, transType, agents or ids)
     * @return 200 with the ledger on success; on failure the exception
     *         propagates → 400 (standard contract)
     */
    @PostMapping("/deposit-enquiry")
    public ResponseEntity<ApiResponse<DepositEnquiryResponse>> depositEnquiry(
            @RequestBody final DepositEnquiryRequest request) {

        log.info("API Request: POST /deposit-enquiry for {} agent(s), fromDate: {}, toDate: {}",
                request.getAgents() != null ? request.getAgents().size() : 0,
                request.getFromDate(), request.getToDate());

        final DepositEnquiryResponse response =
                depositEnquiryService.fetchDepositDetails(request);

        return ResponseEntity.ok(ApiResponse.success(
                "Deposit details retrieved successfully", response));
    }
}
