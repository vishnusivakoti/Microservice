package com.billavenue.bbps.controller;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.entity.BillPayment;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.service.OtpService;

/**
 * Mobile transactions + OTP — slice 10 (BEHAVIOR-MAP rows 33–35), byte-port
 * of the legacy {@code MobileTransactionController}.
 *
 * <p>All three routes are <b>raw</b> (no {@code ApiResponse} envelope) —
 * byte-compat pin (BEHAVIOR-MAP §2.1): row 33 answers a bare JSON array
 * (failure → 500 with an <b>empty body</b>), rows 34–35 answer
 * {@code Map{success,message}} with the legacy status/message pairs
 * (400 for missing/invalid input, 500 for send failure).</p>
 *
 * <p>SMS is <b>user-directed only</b> (standing rule) — with no Twilio
 * credentials the send no-ops and the code lands in the log, exactly like
 * legacy's placeholder-credential behavior. OTP codes are memory-only and
 * never touch the DB.</p>
 *
 * <p>⚠️ Row 33 is an <b>unauthenticated PII lookup</b> — kept for compat
 * exactly as legacy (flagged in BEHAVIOR-MAP; hardening is a later phase).</p>
 */
@RestController
@RequestMapping("/api/v1/mobile")
public class MobileTransactionController {

    private static final Logger log = LoggerFactory.getLogger(MobileTransactionController.class);

    private final BillPaymentRepository billPaymentRepository;
    private final OtpService otpService;

    /**
     * @param billPaymentRepository bill_payments access (raw entity list)
     * @param otpService            in-memory OTP store
     */
    public MobileTransactionController(final BillPaymentRepository billPaymentRepository,
                                       final OtpService otpService) {
        this.billPaymentRepository = billPaymentRepository;
        this.otpService = otpService;
    }

    /**
     * Legacy row 33 — raw {@code List<BillPayment>}, newest first; any
     * failure answers 500 with an empty body (legacy {@code build()}).
     *
     * @param mobileNumber customer mobile to look up
     * @return 200 bare JSON array, or 500 empty body
     */
    @GetMapping("/transactions/{mobileNumber}")
    public ResponseEntity<List<BillPayment>> getTransactionsByMobile(
            @PathVariable final String mobileNumber) {
        try {
            final List<BillPayment> transactions =
                    billPaymentRepository.findByCustomerMobileOrderByCreatedAtDesc(mobileNumber);
            return ResponseEntity.ok(transactions);
        } catch (final Exception e) {
            log.error("Failed to fetch transactions for mobile: {}", mobileNumber, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Legacy row 34 — {@code Map{success,message}} (no envelope). Missing or
     * non-10-digit input → 400; otherwise the OTP service answers (always
     * true → 200; the 500 branch mirrors legacy and is unreachable).
     *
     * @param request {@code {mobileNumber}}
     * @return legacy status/message pair
     */
    @PostMapping("/send-otp")
    public ResponseEntity<Map<String, Object>> sendOtp(@RequestBody final Map<String, String> request) {
        try {
            final String mobileNumber = request.get("mobileNumber");
            if (mobileNumber == null || mobileNumber.isEmpty()) {
                return ResponseEntity.badRequest().body(
                        Map.of("success", false, "message", "Mobile number is required"));
            }

            // Validate mobile number format
            final String cleanMobile = mobileNumber.replaceAll("[^0-9]", "");
            if (cleanMobile.length() != 10) {
                return ResponseEntity.badRequest().body(
                        Map.of("success", false, "message", "Please enter a valid 10-digit mobile number"));
            }

            log.info("Sending OTP to mobile number: {}", mobileNumber);
            final boolean sent = otpService.sendOtp(mobileNumber);
            if (sent) {
                return ResponseEntity.ok(
                        Map.of("success", true, "message", "OTP sent successfully"));
            } else {
                return ResponseEntity.internalServerError().body(
                        Map.of("success", false, "message", "Failed to send OTP. Please try again."));
            }
        } catch (final Exception e) {
            log.error("Error sending OTP", e);
            return ResponseEntity.internalServerError().body(
                    Map.of("success", false, "message", "Internal server error: " + e.getMessage()));
        }
    }

    /**
     * Legacy row 35 — {@code Map{success,message}} (no envelope). Missing
     * fields → 400; bad code → 400 "Invalid OTP"; match → 200 (code
     * consumed). Failure → 500 (legacy {@code "Internal server error"}).
     *
     * @param request {@code {mobileNumber,otp}}
     * @return legacy status/message pair
     */
    @PostMapping("/verify-otp")
    public ResponseEntity<Map<String, Object>> verifyOtp(@RequestBody final Map<String, String> request) {
        try {
            final String mobileNumber = request.get("mobileNumber");
            final String otp = request.get("otp");

            if (mobileNumber == null || otp == null) {
                return ResponseEntity.badRequest().body(
                        Map.of("success", false, "message", "Mobile number and OTP are required"));
            }

            final boolean verified = otpService.verifyOtp(mobileNumber, otp);
            if (verified) {
                return ResponseEntity.ok(
                        Map.of("success", true, "message", "OTP verified successfully"));
            } else {
                return ResponseEntity.badRequest().body(
                        Map.of("success", false, "message", "Invalid OTP"));
            }
        } catch (final Exception e) {
            log.error("Error verifying OTP", e);
            return ResponseEntity.internalServerError().body(
                    Map.of("success", false, "message", "Internal server error"));
        }
    }
}
