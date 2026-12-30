package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.entity.BillPayment;
import com.billavenue.bbps.entity.BillPaymentInputParam;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.OtpService;

/**
 * MockMvc contract tests for the three slice-10 routes (BEHAVIOR-MAP rows
 * 33–35): raw (unenveloped) responses, legacy status/message pairs, and the
 * <b>replicated serialization quirk</b> of row 33 — a {@code BillPayment}
 * carrying {@code inputParams} back-references is an unbreakable Jackson
 * cycle, which legacy hits identically (same entity structure, same mapper
 * config, same Boot 3.2.0) and answers through its catch-all.
 *
 * <p>Row 33 is an unauthenticated PII lookup — kept byte-compatible with
 * legacy on purpose (flagged ⚠️ in BEHAVIOR-MAP; hardening = later phase).
 * Note the entity <b>leaks</b> {@code user}, {@code rawRequest} and
 * {@code rawResponse} — legacy does too (no Jackson annotations on the
 * legacy entity), so the rewrite must not "fix" it here either.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class MobileTransactionControllerTest {

    private static final String EMAIL = "mobile-txn-test@example.com";
    private static final String MOBILE = "9812300009";
    private static final String OTHER_MOBILE = "9812300011";
    private static final String TXN_1 = "CC01MOBTEST0000000000001";
    private static final String TXN_2 = "CC01MOBTEST0000000000002";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BillPaymentRepository billPaymentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** OTP internals are pinned in OtpServiceTest — here only the controller pairs. */
    @MockBean
    private OtpService otpService;

    private Long userId;

    @BeforeEach
    void setUp() {
        cleanup();
        final User user = new User();
        user.setName("Mobile Txn Test");
        user.setEmail(EMAIL);
        user.setPhoneNumber("9812300009");
        user.setPassword("irrelevant-hash");
        user.setEncryptedAadhaar("enc-aadhaar");
        user.setEncryptedPan("enc-pan");
        userId = userRepository.save(user).getId();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    private void cleanup() {
        jdbcTemplate.update(
                "DELETE FROM bill_payment_input_params WHERE bill_payment_id IN "
                        + "(SELECT id FROM bill_payments WHERE customer_mobile IN (?, ?))",
                MOBILE, OTHER_MOBILE);
        jdbcTemplate.update(
                "DELETE FROM bill_payments WHERE customer_mobile IN (?, ?)", MOBILE, OTHER_MOBILE);
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
    }

    private BillPayment payment(final String txnRefId, final String requestId,
                                final boolean withParams) {
        final BillPayment p = new BillPayment();
        p.setUser(userRepository.findByEmail(EMAIL).orElseThrow());
        p.setBillerId("DELECTRICITY01");
        p.setBillerName("Electricity_Dummy");
        p.setResponseCode("000");
        p.setResponseReason("Successful");
        p.setTxnRefId(txnRefId);
        p.setRequestId(requestId);
        p.setRespAmount("90000");
        p.setCustomerMobile(MOBILE);
        p.setPaymentMode("Cash");
        p.setRawRequest("<RawRequest>probe</RawRequest>");
        p.setRawResponse("<RawResponse>probe</RawResponse>");
        if (withParams) {
            final BillPaymentInputParam param = new BillPaymentInputParam();
            param.setParamName("CustomerId");
            param.setParamValue("12345");
            param.setBillPayment(p);
            p.setInputParams(List.of(param));
        } else {
            p.setInputParams(null);
        }
        return billPaymentRepository.save(p);
    }

    // --- row 33: GET /mobile/transactions/{mobileNumber} ---------------------

    @Test
    void transactions_unknownMobile_rawEmptyArray_200() throws Exception {
        mockMvc.perform(get("/api/v1/mobile/transactions/9999999999"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                // raw array — NO ApiResponse envelope (byte-compat pin)
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void transactions_rowsWithoutParams_rawEntityJson_newestFirst_200() throws Exception {
        final BillPayment older = payment(TXN_1, "REQMOB001", false);
        final BillPayment newer = payment(TXN_2, "REQMOB002", false);
        jdbcTemplate.update("UPDATE bill_payments SET created_at = ? WHERE id = ?",
                java.time.LocalDateTime.of(2026, 12, 27, 10, 0, 0), older.getId());
        jdbcTemplate.update("UPDATE bill_payments SET created_at = ? WHERE id = ?",
                java.time.LocalDateTime.of(2026, 12, 28, 10, 0, 0), newer.getId());

        mockMvc.perform(get("/api/v1/mobile/transactions/" + MOBILE))
                .andExpect(status().isOk())
                // raw array, newest first
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].txnRefId").value(TXN_2))
                .andExpect(jsonPath("$[1].txnRefId").value(TXN_1))
                // entity leak — legacy has no Jackson annotations either
                .andExpect(jsonPath("$[0].user.email").value(EMAIL))
                .andExpect(jsonPath("$[0].rawRequest").value("<RawRequest>probe</RawRequest>"))
                .andExpect(jsonPath("$[0].rawResponse").value("<RawResponse>probe</RawResponse>"))
                // established entity JSON shape
                .andExpect(jsonPath("$[0].billerId").value("DELECTRICITY01"))
                .andExpect(jsonPath("$[0].respAmount").value("90000"))
                .andExpect(jsonPath("$[0].customerMobile").value(MOBILE))
                .andExpect(jsonPath("$[0].inputParams", hasSize(0)))
                // JacksonConfig pin: LocalDateTime -> timestamp array
                .andExpect(jsonPath("$[0].createdAt[0]").isNumber());
    }

    /**
     * Row 33 with {@code inputParams} populated: {@code BillPayment.inputParams}
     * → {@code BillPaymentInputParam.billPayment} → same {@code BillPayment}
     * is an unbreakable Jackson cycle. Legacy has the byte-identical structure
     * and mapper (raw ObjectMapper + JavaTimeModule, Boot 3.2.0), so it
     * recurses identically until the stack blows; Jackson then wraps the
     * failure mid-write and the catch-all envelope lands <b>appended</b> to
     * the partial JSON — the response was already committed at status 200,
     * so the handler cannot re-status it. Exact nesting depth (and therefore
     * the truncation point) depends on JVM stack size in BOTH versions; the
     * stable, testable contract is: 200 + leaked nested {@code billPayment}
     * + appended redacted catch-all (legacy echoed the "Infinite recursion"
     * text — message leak, approved 🔧 DESIGN-LOCK §4). The controller's own
     * try/catch never sees it: serialization happens after the handler
     * returns. The frontend cannot parse this body (two JSON values) — same
     * as legacy, so mobile-search errors out for params-bearing rows in both
     * stacks.
     */
    @Test
    void transactions_rowWithInputParams_cycle_committed200_plusAppendedCatchAll() throws Exception {
        payment(TXN_1, "REQMOB001", true);

        final org.springframework.test.web.servlet.MvcResult probe = mockMvc
                .perform(get("/api/v1/mobile/transactions/" + MOBILE)).andReturn();
        final String body = probe.getResponse().getContentAsString();

        org.junit.jupiter.api.Assertions.assertEquals(200, probe.getResponse().getStatus(),
                "cycle breaks mid-write after the response committed");
        // the recursive entity leak is in the payload (legacy leaks it too)
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("\"billPayment\""),
                "nested billPayment leak expected");
        // the catch-all ran but could only append — status stayed committed 200
        org.junit.jupiter.api.Assertions.assertTrue(
                body.contains("\"error\":\"An unexpected error occurred\""),
                "redacted catch-all envelope expected at the tail: "
                        + tail(body));
        org.junit.jupiter.api.Assertions.assertTrue(
                body.indexOf("\"billPayment\"") < body.indexOf("\"success\":false"),
                "envelope must come after the partial array");
    }

    private static String tail(final String body) {
        return body.length() <= 300 ? body : body.substring(body.length() - 300);
    }

    // --- row 34: POST /mobile/send-otp ---------------------------------------

    @Test
    void sendOtp_missingMobileNumber_400() throws Exception {
        mockMvc.perform(post("/api/v1/mobile/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Mobile number is required"));
    }

    @Test
    void sendOtp_nonTenDigit_400() throws Exception {
        mockMvc.perform(post("/api/v1/mobile/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Please enter a valid 10-digit mobile number"));
    }

    @Test
    void sendOtp_valid_200() throws Exception {
        when(otpService.sendOtp("9812345670")).thenReturn(true);

        mockMvc.perform(post("/api/v1/mobile/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("OTP sent successfully"));
    }

    @Test
    void sendOtp_serviceFalse_500() throws Exception {
        // dead code in legacy (OtpService always returns true) — mirrored anyway
        when(otpService.sendOtp("9812345670")).thenReturn(false);

        mockMvc.perform(post("/api/v1/mobile/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Failed to send OTP. Please try again."));
    }

    // --- row 35: POST /mobile/verify-otp -------------------------------------

    @Test
    void verifyOtp_missingFields_400() throws Exception {
        mockMvc.perform(post("/api/v1/mobile/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Mobile number and OTP are required"));
    }

    @Test
    void verifyOtp_invalid_400() throws Exception {
        when(otpService.verifyOtp("9812345670", "000000")).thenReturn(false);

        mockMvc.perform(post("/api/v1/mobile/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid OTP"));
    }

    @Test
    void verifyOtp_valid_200() throws Exception {
        when(otpService.verifyOtp("9812345670", "123456")).thenReturn(true);

        mockMvc.perform(post("/api/v1/mobile/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\",\"otp\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("OTP verified successfully"));
    }

    @Test
    void otp_neverTouchesDatabase() throws Exception {
        // structural pin of the standing rule: the OTP flow reads/writes no
        // table — send/verify go through the (mocked) in-memory service only.
        final int before = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_payments", Integer.class);
        when(otpService.sendOtp("9812345670")).thenReturn(true);
        mockMvc.perform(post("/api/v1/mobile/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobileNumber\":\"9812345670\"}"))
                .andExpect(status().isOk());
        final int after = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_payments", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(before, after,
                "OTP flow must not write any payment row");
    }
}
