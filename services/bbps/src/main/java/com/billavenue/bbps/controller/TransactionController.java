package com.billavenue.bbps.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.entity.Transaction;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.TransactionRepository;
import com.billavenue.bbps.repository.UserRepository;

/**
 * Transaction history/search — slice 9 (BEHAVIOR-MAP rows 29–32), byte-port
 * of the legacy {@code TransactionController} (BBPS-BACKEND).
 *
 * <p>Legacy quirks <b>replicated deliberately</b> (compat first):
 * <ul>
 *   <li><b>/history</b> wraps everything in try/catch — anonymous callers or
 *       a failed user lookup answer <b>HTTP 200 with an empty list</b>
 *       (row 29 pin);</li>
 *   <li><b>/category</b> and both <b>/search/*</b> routes have <b>no</b>
 *       try/catch — an anonymous request dies on the principal lookup and
 *       falls to the global handler → <b>HTTP 500</b> (row 30 pins anon→500;
 *       rows 31–32 share the identical code shape). Per the approved
 *       DESIGN-LOCK §4 deviation the 500 body carries the redacted catch-all
 *       message instead of legacy's exception echo; the status code is
 *       unchanged.</li>
 * </ul>
 * Responses are entity JSON — the {@code Transaction} field set (and order)
 * mirrors legacy exactly; {@code paymentResponse} stays {@code @JsonIgnore}.</p>
 */
@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private static final Logger log = LoggerFactory.getLogger(TransactionController.class);

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;

    /**
     * @param transactionRepository transactions table access
     * @param userRepository        user lookup by email (principal)
     */
    public TransactionController(final TransactionRepository transactionRepository,
                                 final UserRepository userRepository) {
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
    }

    /**
     * Legacy row 29 — full try/catch: any failure (anonymous principal,
     * unknown user, query error) degrades to 200 + empty list.
     *
     * @return 200 {@code ApiResponse<List<Transaction>>} (possibly empty)
     */
    @GetMapping("/history")
    public ResponseEntity<ApiResponse<List<Transaction>>> getTransactionHistory() {
        try {
            final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            final String email = auth.getName();

            final User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("User not found"));

            final List<Transaction> transactions =
                    transactionRepository.findByUserIdOrderByTransactionDateDesc(user.getId());

            return ResponseEntity.ok(ApiResponse.success("Transaction history retrieved", transactions));
        } catch (final Exception e) {
            log.error("Error fetching transaction history", e);
            return ResponseEntity.ok(ApiResponse.success("Transaction history retrieved", List.of()));
        }
    }

    /**
     * Legacy row 30 — <b>no</b> try/catch (quirk pinned by the map): an
     * anonymous/unknown principal propagates to the global handler → 500.
     *
     * @param category free-text category, mapped to a billerId substring
     * @return 200 with the filtered list, or 500 for anonymous callers
     */
    @GetMapping("/category/{category}")
    public ResponseEntity<ApiResponse<List<Transaction>>> getTransactionsByCategory(
            @PathVariable final String category) {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        final String email = auth.getName();

        final User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Map category to biller ID patterns
        final String pattern = getCategoryPattern(category);
        final List<Transaction> transactions = transactionRepository
                .findByUserIdAndBillerIdContainingOrderByTransactionDateDesc(user.getId(), pattern);

        return ResponseEntity.ok(ApiResponse.success("Transactions retrieved for " + category, transactions));
    }

    /**
     * Legacy row 31 — partial match on the transaction reference; no
     * try/catch (anonymous → 500, same as row 30).
     *
     * @param txnRefId transaction reference (substring match)
     * @return 200 with matching rows
     */
    @GetMapping("/search/txn-ref/{txnRefId}")
    public ResponseEntity<ApiResponse<List<Transaction>>> searchByTxnRefId(
            @PathVariable final String txnRefId) {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        final String email = auth.getName();

        final User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        final List<Transaction> transactions = transactionRepository
                .findByUserIdAndTransactionRefIdContainingOrderByTransactionDateDesc(user.getId(), txnRefId);

        return ResponseEntity.ok(ApiResponse.success("Transactions found", transactions));
    }

    /**
     * Legacy row 32 — partial match on the request id; no try/catch
     * (anonymous → 500, same as row 30).
     *
     * @param requestId request id (substring match)
     * @return 200 with matching rows
     */
    @GetMapping("/search/request-id/{requestId}")
    public ResponseEntity<ApiResponse<List<Transaction>>> searchByRequestId(
            @PathVariable final String requestId) {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        final String email = auth.getName();

        final User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        final List<Transaction> transactions = transactionRepository
                .findByUserIdAndRequestIdContainingOrderByTransactionDateDesc(user.getId(), requestId);

        return ResponseEntity.ok(ApiResponse.success("Transactions found", transactions));
    }

    /**
     * Legacy category → billerId substring table (BBPS-BACKEND line 85–98),
     * including the empty-string default (matches all of the user's rows).
     *
     * @param category path variable as sent by the caller
     * @return the LIKE pattern fragment
     */
    private String getCategoryPattern(final String category) {
        return switch (category.toLowerCase()) {
            case "electricity" -> "ELECT";
            case "broadband" -> "DIG08";
            case "dth" -> "DIG05";
            case "mobile prepaid" -> "OTME";
            case "mobile postpaid" -> "DIG06";
            case "fastag" -> "FASTAG";
            case "lpg gas" -> "GAS";
            case "insurance" -> "GI";
            case "loan" -> "LOAN";
            default -> "";
        };
    }
}
