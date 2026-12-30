package com.billavenue.bbps.controller;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.transaction.annotation.Transactional;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.BillPaymentResponse;
import com.billavenue.bbps.dto.GeneratePaymentRequest;
import com.billavenue.bbps.dto.TransactionDTO;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.BillPaymentService;

/**
 * Bill Payment endpoints under {@code /api/v2/billavenue} — routes, messages
 * and quirks byte-compatible with the legacy {@code NewBillPaymentController}:
 *
 * <ul>
 *   <li>{@code POST /bill-payment} → message
 *       {@code "Payment processed successfully"} (kept even for CU error
 *       codes — legacy quirk);</li>
 *   <li>{@code POST /generate-payment-request} → message
 *       {@code "Payment request generated successfully"}; the log line
 *       dereferences {@code billFetchResponse.getBillerId()} exactly like
 *       legacy, so a body without {@code billFetchResponse} NPEs → 500
 *       (compat);</li>
 *   <li>{@code GET /transactions} → explicit <b>401</b> when the
 *       SecurityContext authentication is null/not authenticated, <b>404</b>
 *       for an unknown user (verified live 2026-12-27: no-token calls land
 *       here because the anonymous auth counts as authenticated →
 *       {@code "User not found"}), else 200 with the mapped list;</li>
 *   <li>no bean validation anywhere (CU enforces the document rules).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v2/billavenue")
public class NewBillPaymentController {

    private static final Logger log = LoggerFactory.getLogger(NewBillPaymentController.class);

    private final BillPaymentService billPaymentService;
    private final BillPaymentRepository billPaymentRepository;
    private final UserRepository userRepository;

    /**
     * @param billPaymentService   payment business logic
     * @param billPaymentRepository payment audit store
     * @param userRepository       user lookup for /transactions
     */
    public NewBillPaymentController(final BillPaymentService billPaymentService,
                                    final BillPaymentRepository billPaymentRepository,
                                    final UserRepository userRepository) {
        this.billPaymentService = billPaymentService;
        this.billPaymentRepository = billPaymentRepository;
        this.userRepository = userRepository;
    }

    /**
     * Executes a bill payment.
     *
     * @param request payment request body (no validation — CU enforces)
     * @return 200 {@code ApiResponse<BillPaymentResponse>}
     */
    @PostMapping("/bill-payment")
    public ResponseEntity<ApiResponse<BillPaymentResponse>> makePayment(
            @RequestBody final BillPaymentRequest request) {
        log.info("API Request: POST /bill-payment for billerId: {}", request.getBillerId());

        final BillPaymentResponse response = billPaymentService.makePayment(request);

        return ResponseEntity.ok(ApiResponse.success("Payment processed successfully", response));
    }

    /**
     * Builds a payment request from a fetch pair (local computation only).
     *
     * @param request fetch request + fetch response + payment mode
     * @return 200 {@code ApiResponse<BillPaymentRequest>}
     */
    @PostMapping("/generate-payment-request")
    public ResponseEntity<ApiResponse<BillPaymentRequest>> generatePaymentRequest(
            @RequestBody final GeneratePaymentRequest request) {
        log.info("API Request: POST /generate-payment-request for billerId: {}",
                request.getBillFetchResponse().getBillerId());

        final BillPaymentRequest paymentRequest = billPaymentService.generatePaymentRequest(request);

        return ResponseEntity.ok(ApiResponse.success("Payment request generated successfully",
                paymentRequest));
    }

    /**
     * Current user's payment history (first input param = consumer number).
     *
     * <p>Runs inside a read-only transaction: this app boots with
     * {@code spring.jpa.open-in-view=false}, so the LAZY
     * {@code inputParams} collection of each row must be initialized inside a
     * session (legacy relied on OSIV instead — behavior-identical, see
     * DESIGN-LOCK §4).</p>
     *
     * @return 200 list, 401 unauthenticated, 404 unknown user (legacy quirks)
     */
    @GetMapping("/transactions")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<TransactionDTO>>> getUserTransactions() {
        log.info("API Request: GET /transactions");

        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(401).body(ApiResponse.error("User not authenticated"));
        }

        final String email = authentication.getName();
        final Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isEmpty()) {
            return ResponseEntity.status(404).body(ApiResponse.error("User not found"));
        }

        final List<TransactionDTO> transactions =
                billPaymentRepository.findByUserId(userOpt.get().getId())
                .stream()
                .map(payment -> {
                    final String consumerNumber = payment.getInputParams() != null
                            && !payment.getInputParams().isEmpty()
                            ? payment.getInputParams().get(0).getParamValue()
                            : "N/A";

                    return new TransactionDTO(
                            payment.getId(),
                            payment.getCreatedAt(),
                            payment.getBillerName(),
                            consumerNumber,
                            payment.getTxnRefId(),
                            payment.getRequestId(),
                            payment.getRespAmount(),
                            payment.getPaymentMode(),
                            payment.getResponseCode(),
                            payment.getResponseReason());
                })
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Transactions fetched successfully",
                transactions));
    }
}
