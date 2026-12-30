package com.billavenue.bbps.controller;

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
import com.billavenue.bbps.dto.TransactionStatusRequest;
import com.billavenue.bbps.dto.TransactionStatusResponse;
import com.billavenue.bbps.service.TransactionStatusService;

/**
 * Transaction Status endpoints under {@code /api/v1/billavenue} — routes,
 * messages and quirks byte-compatible with the legacy
 * {@code TransactionStatusController} (read the legacy source in full before
 * changing anything here):
 *
 * <ul>
 *   <li>{@code POST /transaction-status} → message
 *       {@code "Transaction status retrieved successfully"};</li>
 *   <li>{@code GET /transaction-status/{trackType}/{trackValue}} → same
 *       envelope; builds a request with only the two path variables
 *       ({@code fromDate}/{@code toDate} stay null → omitted from the XML,
 *       legacy lines 38–40) — the GET still triggers the upstream POST;</li>
 *   <li>no bean validation anywhere (legacy has none — the CU enforces doc
 *       rules 2473–2533 and answers with document error codes).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class TransactionStatusController {

    private static final Logger log = LoggerFactory.getLogger(TransactionStatusController.class);

    private final TransactionStatusService transactionStatusService;

    /**
     * @param transactionStatusService transaction status business logic
     */
    public TransactionStatusController(final TransactionStatusService transactionStatusService) {
        this.transactionStatusService = transactionStatusService;
    }

    /**
     * Status query with the full request body (trackType/trackValue/fromDate/
     * toDate).
     *
     * @param request status request body (no validation — CU enforces)
     * @return 200 {@code ApiResponse<TransactionStatusResponse>}
     */
    @PostMapping("/transaction-status")
    public ResponseEntity<ApiResponse<TransactionStatusResponse>> getTransactionStatus(
            @RequestBody final TransactionStatusRequest request) {
        log.info("API Request: POST /transaction-status for trackType: {}", request.getTrackType());

        final TransactionStatusResponse response =
                transactionStatusService.getTransactionStatus(request);

        return ResponseEntity.ok(ApiResponse.success("Transaction status retrieved successfully", response));
    }

    /**
     * Status query by path variables only (legacy GET route — no date range).
     *
     * @param trackType  TRANS_REF_ID | MOBILE_NO | REQUEST_ID
     * @param trackValue value of the selected track type
     * @return 200 {@code ApiResponse<TransactionStatusResponse>}
     */
    @GetMapping("/transaction-status/{trackType}/{trackValue}")
    public ResponseEntity<ApiResponse<TransactionStatusResponse>> getTransactionStatusByPath(
            @PathVariable final String trackType,
            @PathVariable final String trackValue) {
        log.info("API Request: GET /transaction-status/{}/{}", trackType, trackValue);

        final TransactionStatusRequest request = new TransactionStatusRequest();
        request.setTrackType(trackType);
        request.setTrackValue(trackValue);

        final TransactionStatusResponse response =
                transactionStatusService.getTransactionStatus(request);

        return ResponseEntity.ok(ApiResponse.success("Transaction status retrieved successfully", response));
    }
}
