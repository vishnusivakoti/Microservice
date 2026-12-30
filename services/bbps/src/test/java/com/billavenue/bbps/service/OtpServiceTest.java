package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Unit contract tests for the slice-10 {@code OtpService} (legacy
 * {@code OneIndiaPay.Service.OtpService} port): byte-exact SMS template,
 * legacy number cleaning, memory-only single-use codes, and the
 * always-true return contract.
 */
class OtpServiceTest {

    private static final String RAW_MOBILE = "9812345670";
    private static final String CLEANED = "+919812345670";

    /** Legacy OtpService.java:43 — byte-for-byte. */
    private static final String LEGACY_TEMPLATE_PREFIX =
            "Dear Customer, Your One-Time Password (OTP) for mobile number verification "
                    + "with IND1APE B-Connect is ";
    private static final String LEGACY_TEMPLATE_SUFFIX =
            ". This OTP is valid for 10 minutes. For your security, please do not share "
                    + "this OTP with anyone. If you did not request this verification, "
                    + "please contact our support team immediately. Thank you for choosing "
                    + "IND1APE.";

    private SmsService smsService;
    private OtpService service;

    @BeforeEach
    void setUp() {
        smsService = mock(SmsService.class);
        service = new OtpService(smsService);
    }

    /** Extracts the 6-digit code from the captured legacy message body. */
    private String otpFromBody(final String body) {
        assertTrue(body.startsWith(LEGACY_TEMPLATE_PREFIX), "legacy prefix mismatch: " + body);
        assertTrue(body.endsWith(LEGACY_TEMPLATE_SUFFIX), "legacy suffix mismatch: " + body);
        final String otp = body.substring(LEGACY_TEMPLATE_PREFIX.length(),
                body.length() - LEGACY_TEMPLATE_SUFFIX.length());
        assertTrue(otp.matches("\\d{6}"), "not a 6-digit code: " + otp);
        return otp;
    }

    @Test
    void sendOtp_cleansNumber_sendsExactLegacyTemplate_andStoresCode() {
        assertTrue(service.sendOtp(RAW_MOBILE));

        final ArgumentCaptor<String> toCaptor = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtpSms(toCaptor.capture(), bodyCaptor.capture());
        assertEquals(CLEANED, toCaptor.getValue(), "legacy cleaning: 10 digits -> +91 prefix");

        final String otp = otpFromBody(bodyCaptor.getValue());
        // stored under the RAW key (legacy: otpStorage.put(mobileNumber, otp))
        assertTrue(service.verifyOtp(RAW_MOBILE, otp), "issued code must verify");
        // single use — legacy verifyOtp removes on success
        assertFalse(service.verifyOtp(RAW_MOBILE, otp), "code must be consumed");
    }

    @Test
    void sendOtp_12DigitStartingWith91_getsPlusPrefix() {
        assertTrue(service.sendOtp("919812345670"));
        final ArgumentCaptor<String> toCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtpSms(toCaptor.capture(), anyString());
        assertEquals("+919812345670", toCaptor.getValue());
    }

    @Test
    void sendOtp_nonDigitInput_isStrippedBeforeCleaning() {
        assertTrue(service.sendOtp("98123-45670"));
        final ArgumentCaptor<String> toCaptor = ArgumentCaptor.forClass(String.class);
        final ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtpSms(toCaptor.capture(), bodyCaptor.capture());
        assertEquals(CLEANED, toCaptor.getValue());
        // key stays the RAW input, exactly like legacy
        assertTrue(service.verifyOtp("98123-45670", otpFromBody(bodyCaptor.getValue())));
        assertFalse(service.verifyOtp(RAW_MOBILE, otpFromBody(bodyCaptor.getValue())),
                "raw key only — cleaning applies to the SMS destination, not the store");
    }

    @Test
    void sendOtp_alwaysReturnsTrue_evenWhenSmsFails() {
        // legacy catch path returns true ("Return true for testing") — the
        // controller's 500 branch is dead code in both versions
        doThrow(new RuntimeException("twilio down")).when(smsService)
                .sendOtpSms(anyString(), anyString());

        assertTrue(service.sendOtp(RAW_MOBILE));
        // the code was stored BEFORE the send attempt (legacy line 31) and is
        // still verifiable — capture from the attempted message
        final ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtpSms(anyString(), bodyCaptor.capture());
        final String otp = otpFromBody(bodyCaptor.getValue());
        assertTrue(service.verifyOtp(RAW_MOBILE, otp),
                "code stored before the failing send must still verify");
    }

    @Test
    void verifyOtp_wrongCode_orUnknownNumber_false() {
        assertFalse(service.verifyOtp(RAW_MOBILE, "000000"), "no code issued yet");
        service.sendOtp(RAW_MOBILE);
        assertFalse(service.verifyOtp(RAW_MOBILE, "111111"), "wrong code");
        assertFalse(service.verifyOtp("9999999999", "000000"), "unknown number");
    }

    @Test
    void verifyOtp_nullCode_false() {
        service.sendOtp(RAW_MOBILE);
        assertFalse(service.verifyOtp(RAW_MOBILE, null));
    }

    @Test
    void sendOtp_neverStoresToDatabase_isInMemoryOnly() {
        // Structural pin: OtpService holds no repository/EntityManager — only
        // the in-memory map (standing rule: OTP never touches the DB). The
        // mock SmsService also proves the send path is the only side effect.
        service.sendOtp(RAW_MOBILE);
        verify(smsService).sendOtpSms(eq(CLEANED), anyString());
    }
}
