package com.billavenue.bbps.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

/**
 * SMS side-channel — behavior-identical port of the legacy Twilio
 * {@code SmsService} without the Twilio SDK:
 *
 * <ul>
 *   <li>Legacy hardcoded placeholder credentials ({@code YOUR_TWILIO_SID} /
 *       {@code YOUR_TWILIO_TOKEN}), so every send threw and was swallowed —
 *       <b>net effect: legacy never actually sends an SMS</b>. With no
 *       credentials configured this class likewise logs and returns;</li>
 *   <li>with real credentials ({@code twilio.account-sid} /
 *       {@code twilio.auth-token} / {@code twilio.from-phone}, env-only per
 *       the design lock) it calls the Twilio REST API directly via
 *       RestTemplate (Basic auth) — no new Maven dependency;</li>
 *   <li>every failure is swallowed and logged, exactly like legacy
 *       ({@code catch (Exception) → System.err}) — SMS can never fail a
 *       payment or a complaint;</li>
 *   <li>message formats are byte-for-byte the legacy templates.</li>
 * </ul>
 */
@Service
public class SmsService {

    private static final Logger log = LoggerFactory.getLogger(SmsService.class);

    private static final String TWILIO_MESSAGES_URL =
            "https://api.twilio.com/2010-04-01/Accounts/%s/Messages.json";

    @Value("${twilio.account-sid:}")
    private String accountSid;

    @Value("${twilio.auth-token:}")
    private String authToken;

    @Value("${twilio.from-phone:}")
    private String fromPhone;

    private final RestTemplate restTemplate;

    /** @param restTemplate upstream client (same 300 s read timeout config; SMS calls are fast). */
    public SmsService(final RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /**
     * Payment-success SMS — exact legacy template
     * (legacy SmsService.java:23-28).
     *
     * @param toPhone       customer mobile (10 digits, prefixed +91)
     * @param amount        formatted amount, e.g. {@code ₹900}
     * @param billerName    biller display name (fallback "Bill")
     * @param consumerNo    first input param value (may be empty)
     * @param txnRefId      BillAvenue transaction reference
     * @param paymentChannel payment mode (fallback "Cash")
     */
    public void sendPaymentSuccessSms(final String toPhone, final String amount,
                                      final String billerName, final String consumerNo,
                                      final String txnRefId, final String paymentChannel) {
        final String messageBody = String.format(
                "Thank you for payment of %s against %s, Consumer no%s, B-connect Txn ID %s on %s vide %s.",
                amount, billerName, consumerNo, txnRefId,
                java.time.LocalDateTime.now().format(
                        java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")),
                paymentChannel);

        sendSms(toPhone, messageBody);
    }

    /**
     * Complaint-registration SMS — exact legacy template
     * (legacy SmsService.java:34-39); used by slice 5 (complaints).
     *
     * @param toPhone      customer mobile
     * @param txnRefId     transaction reference
     * @param complaintId  complaint id
     */
    public void sendComplaintRegistrationSms(final String toPhone, final String txnRefId,
                                             final String complaintId) {
        final String messageBody = String.format(
                "Your Complaint has been registered successfully for B-connect Txn ID %s. Your Complaint ID is %s. "
                        + "You can track status of your complaint using your Complaint ID.",
                txnRefId, complaintId);

        sendSms(toPhone, messageBody);
    }

    /**
     * OTP message — slice 10 port of legacy {@code OtpService}'s direct
     * Twilio call (legacy lines 47–51 passed the <b>already cleaned</b>
     * {@code +91…} number straight to Twilio, so this variant must not add
     * another country-code prefix). Behavior otherwise identical to
     * {@link #sendSms(String, String)}: credentials-gated, never throws.
     *
     * @param fullNumber   destination in full international form ({@code +91…})
     * @param messageBody  full message text (byte-exact legacy OTP template)
     */
    public void sendOtpSms(final String fullNumber, final String messageBody) {
        sendSmsTo(fullNumber, messageBody);
    }

    /**
     * Sends via the Twilio REST API when credentials are configured; otherwise
     * no-ops (legacy net effect with its placeholder credentials). Never
     * throws.
     *
     * @param toPhone     destination (10-digit Indian mobile)
     * @param messageBody full message text
     */
    private void sendSms(final String toPhone, final String messageBody) {
        sendSmsTo("+91" + toPhone, messageBody);
    }

    /**
     * Shared send path — {@code to} is the final {@code To} value in
     * international form.
     *
     * @param to          destination exactly as sent to Twilio
     * @param messageBody full message text
     */
    private void sendSmsTo(final String to, final String messageBody) {
        try {
            if (accountSid == null || accountSid.isEmpty()
                    || accountSid.equals("YOUR_TWILIO_SID")
                    || authToken == null || authToken.isEmpty()
                    || fromPhone == null || fromPhone.isEmpty()) {
                log.debug("SMS skipped (no Twilio credentials configured) to {}: {}",
                        to, messageBody);
                return;
            }

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.set("Authorization", "Basic "
                    + java.util.Base64.getEncoder().encodeToString(
                            (accountSid + ":" + authToken).getBytes(java.nio.charset.StandardCharsets.UTF_8)));

            final MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("To", to);
            form.add("From", fromPhone);
            form.add("Body", messageBody);

            final String url = String.format(TWILIO_MESSAGES_URL, accountSid);
            final String responseBody = restTemplate.postForObject(url,
                    new HttpEntity<>(form, headers), String.class);
            log.info("SMS sent successfully: {}", responseBody);
        } catch (Exception e) {
            log.error("Failed to send SMS: {}", e.getMessage());
        }
    }
}
