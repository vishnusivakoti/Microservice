package com.billavenue.bbps.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.Ccf1PreviewRequest;
import com.billavenue.bbps.dto.Ccf1PreviewResponse;
import com.billavenue.bbps.service.Ccf1PreviewService;

/**
 * CCF1 fee preview — <b>additive</b> route (not in either BillAvenue PDF;
 * audit §8, user-approved 2026-12-29): the retailer sees the convenience
 * fee before collecting cash.
 *
 * <p>Standard 400 contract (no legacy quirk — this route never existed in
 * legacy): invalid input throws {@code BillAvenueException} → global
 * handler → HTTP 400 with message == error.</p>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class Ccf1PreviewController {

    private static final Logger log = LoggerFactory.getLogger(Ccf1PreviewController.class);

    private final Ccf1PreviewService ccf1PreviewService;

    /**
     * @param ccf1PreviewService fee quotation logic
     */
    public Ccf1PreviewController(final Ccf1PreviewService ccf1PreviewService) {
        this.ccf1PreviewService = ccf1PreviewService;
    }

    /**
     * Quote the CCF1 fee (incl. 18% GST) for a biller + amount.
     *
     * @param request billerId + amount in paise (both required)
     * @return 200 success envelope with the fee quote, or 400 on bad input
     */
    @PostMapping("/ccf1-preview")
    public ResponseEntity<ApiResponse<Ccf1PreviewResponse>> preview(
            @RequestBody final Ccf1PreviewRequest request) {

        log.info("API Request: POST /ccf1-preview for billerId: {}, amount: {}",
                request != null ? request.getBillerId() : null,
                request != null ? request.getAmount() : null);

        final Ccf1PreviewResponse response = ccf1PreviewService.preview(request);
        return ResponseEntity.ok(ApiResponse.success(
                "CCF1 preview generated successfully", response));
    }
}
