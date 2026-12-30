package com.billavenue.bbps.service;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * OTP store for the slice-10 mobile-search gate (BEHAVIOR-MAP rows 34–35) —
 * behavior-identical port of the legacy {@code OtpService}:
 *
 * <ul>
 *   <li>codes live in an in-memory {@link ConcurrentHashMap} only — <b>never
 *       persisted to the DB</b> (standing rule). No TTL, exactly like legacy:
 *       the "valid for 10 minutes" wording in the SMS text was never enforced
 *       by the code, and verify removes the code on success (single use);</li>
 *   <li>{@link #sendOtp(String)} <b>always returns true</b> — legacy returned
 *       true on both the success and the failure path ("For testing purposes …
 *       return true", legacy lines 61), so the controller's 500 branch is dead
 *       code in legacy and here;</li>
 *   <li>the SMS text is the <b>byte-exact legacy template</b>; sending goes
 *       through {@link SmsService} (Twilio REST) — with no credentials
 *       configured it no-ops, which is legacy's net effect with its
 *       placeholder SID/token (the message never actually left legacy either);</li>
 *   <li>like legacy, the issued code is <b>logged</b> so UAT can exercise
 *       {@code /verify-otp} when no live SMS is configured.</li>
 * </ul>
 *
 * <p>Note: legacy's failure path stored a <i>second, regenerated</i> code
 * before returning true. {@link SmsService} swallows send failures internally,
 * so that branch is unreachable here — no observable difference: when a send
 * fails neither version delivers the SMS, and the code readable from our log
 * is the one {@code /verify-otp} accepts.</p>
 */
@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);

    private final Map<String, String> otpStorage = new ConcurrentHashMap<>();
    private final Random random = new Random();
    private final SmsService smsService;

    /**
     * @param smsService SMS side-channel (no-ops without Twilio credentials)
     */
    public OtpService(final SmsService smsService) {
        this.smsService = smsService;
    }

    /**
     * Generates and stores a 6-digit code, then attempts the SMS. Always
     * returns {@code true} (legacy contract — controller 500 branch dead).
     *
     * @param mobileNumber raw mobile number as sent by the caller (storage key)
     * @return always {@code true}
     */
    public boolean sendOtp(final String mobileNumber) {
        try {
            final String otp = generateOtp();
            otpStorage.put(mobileNumber, otp);

            // Legacy number cleaning (OtpService.java:34-41) — the non-digit
            // strip means the startsWith("+") check is dead, kept for parity.
            String cleanMobile = mobileNumber.replaceAll("[^0-9]", "");
            if (cleanMobile.length() == 10) {
                cleanMobile = "+91" + cleanMobile;
            } else if (cleanMobile.length() == 12 && cleanMobile.startsWith("91")) {
                cleanMobile = "+" + cleanMobile;
            } else if (!cleanMobile.startsWith("+")) {
                cleanMobile = "+91" + cleanMobile;
            }

            final String messageBody = "Dear Customer, Your One-Time Password (OTP) "
                    + "for mobile number verification with IND1APE B-Connect is " + otp
                    + ". This OTP is valid for 10 minutes. For your security, please do "
                    + "not share this OTP with anyone. If you did not request this "
                    + "verification, please contact our support team immediately. "
                    + "Thank you for choosing IND1APE.";

            log.info("Attempting to send OTP to: {}", cleanMobile);
            smsService.sendOtpSms(cleanMobile, messageBody);
            log.info("OTP issued for {}: {}", cleanMobile, otp);
            return true;
        } catch (final Exception e) {
            log.error("Failed to send OTP to {}", mobileNumber, e);
            // Legacy parity: an OTP failure never fails the request.
            return true;
        }
    }

    /**
     * Verifies a code against the in-memory store; a match removes it
     * (single use), exactly like legacy {@code verifyOtp}.
     *
     * @param mobileNumber the raw key the code was stored under
     * @param otp          the code to check
     * @return {@code true} on match (code consumed), {@code false} otherwise
     */
    public boolean verifyOtp(final String mobileNumber, final String otp) {
        final String storedOtp = otpStorage.get(mobileNumber);
        if (storedOtp != null && storedOtp.equals(otp)) {
            otpStorage.remove(mobileNumber);
            return true;
        }
        return false;
    }

    /**
     * Legacy 6-digit generator ({@code String.format("%06d", …)}).
     *
     * @return zero-padded 6-digit code
     */
    private String generateOtp() {
        return String.format("%06d", random.nextInt(1000000));
    }
}
