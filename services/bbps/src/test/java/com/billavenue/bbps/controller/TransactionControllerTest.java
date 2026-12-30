package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.entity.Transaction;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.repository.TransactionRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.billavenue.bbps.service.JwtService;

/**
 * MockMvc contract tests for the four slice-9 routes (BEHAVIOR-MAP rows
 * 29–32): envelope/message pins, entity JSON field set (incl.
 * {@code transactionDate} string form and the {@code paymentResponse}
 * {@code @JsonIgnore}), the category pattern table, partial-match search,
 * and the <b>replicated legacy quirks</b> — /history anonymous → 200 empty
 * list, /category + /search anonymous → 500.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TransactionControllerTest {

    private static final String EMAIL = "txn-controller-test@example.com";
    private static final String MOBILE = "9812345670";

    private static final String TXN_ELECT = "CC01TXNTEST0000000000000001";
    private static final String TXN_DTH = "CC01TXNTEST0000000000000002";
    private static final String TXN_PREPAID = "CC01TXNTEST0000000000000003";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    private Long userId;
    private String token;

    private Transaction row(final String billerId, final String txnRefId, final String requestId) {
        final Transaction t = new Transaction();
        t.setUserId(userId);
        t.setBillerId(billerId);
        t.setBillerName("Biller " + billerId);
        t.setTransactionRefId(txnRefId);
        t.setRequestId(requestId);
        t.setAmount("1500");
        t.setCustomerMobile(MOBILE);
        t.setConsumerNumber("CONSUMER" + requestId);
        t.setPaymentMode("Cash");
        t.setStatus("SUCCESS");
        t.setResponseCode("000");
        t.setResponseMessage("SUCCESS");
        return t;
    }

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);

        final User user = new User();
        user.setName("Txn Controller Test");
        user.setEmail(EMAIL);
        user.setPhoneNumber("9812345670");
        user.setPassword("irrelevant-hash");
        user.setEncryptedAadhaar("enc-aadhaar");
        user.setEncryptedPan("enc-pan");
        userId = userRepository.save(user).getId();
        token = jwtService.generateToken(EMAIL, userId);

        final Transaction elect = row("ELECT00000NAT99", TXN_ELECT, "REQTEST001");
        final Transaction dth = row("DUMMY0000DIG05", TXN_DTH, "REQTEST002");
        final Transaction prepaid = row("PREP00000NAT8K", TXN_PREPAID, "REQTEST003");
        transactionRepository.saveAll(List.of(elect, dth, prepaid));

        // Deterministic ordering regardless of @CreationTimestamp resolution:
        // history must return newest-first (DTH 01-03, PREPAID 01-02, ELECT 01-01).
        jdbcTemplate.update("UPDATE transactions SET transaction_date = ? WHERE request_id = 'REQTEST001'",
                java.time.LocalDateTime.of(2026, 1, 1, 10, 0, 0));
        jdbcTemplate.update("UPDATE transactions SET transaction_date = ? WHERE request_id = 'REQTEST002'",
                java.time.LocalDateTime.of(2026, 1, 3, 10, 0, 0));
        jdbcTemplate.update("UPDATE transactions SET transaction_date = ? WHERE request_id = 'REQTEST003'",
                java.time.LocalDateTime.of(2026, 1, 2, 10, 0, 0));
    }

    @AfterEach
    void tearDown() {
        transactionRepository.deleteAll();
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
    }

    // --- row 29: GET /history ------------------------------------------------

    @Test
    void history_anonymous_200EmptyList_quirk() throws Exception {
        // legacy: try/catch swallows the principal failure -> 200 + []
        mockMvc.perform(get("/api/v1/transactions/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Transaction history retrieved"))
                .andExpect(jsonPath("$.data", hasSize(0)))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void history_authenticated_200_newestFirst_entityJsonPins() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Transaction history retrieved"))
                .andExpect(jsonPath("$.data", hasSize(3)))
                // newest first
                .andExpect(jsonPath("$.data[0].transactionRefId").value(TXN_DTH))
                .andExpect(jsonPath("$.data[1].transactionRefId").value(TXN_PREPAID))
                .andExpect(jsonPath("$.data[2].transactionRefId").value(TXN_ELECT))
                // entity JSON field set (legacy Transaction, §2.4)
                .andExpect(jsonPath("$.data[0].userId").value(userId.intValue()))
                .andExpect(jsonPath("$.data[0].billerId").value("DUMMY0000DIG05"))
                .andExpect(jsonPath("$.data[0].amount").value("1500"))
                .andExpect(jsonPath("$.data[0].customerMobile").value(MOBILE))
                .andExpect(jsonPath("$.data[0].responseCode").value("000"))
                // @JsonFormat pin: ISO-like STRING (not the timestamp array)
                .andExpect(jsonPath("$.data[0].transactionDate")
                        .value(matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}")))
                // raw CU XML never leaks (legacy @JsonIgnore)
                .andExpect(jsonPath("$.data[0].paymentResponse").doesNotExist())
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    // --- row 30: GET /category/{category} ------------------------------------

    @Test
    void category_electricity_filtersByPattern() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/category/Electricity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Transactions retrieved for Electricity"))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].billerId").value("ELECT00000NAT99"));
    }

    @Test
    void category_unknownCategory_emptyPattern_matchesAll() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/category/Travel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Transactions retrieved for Travel"))
                .andExpect(jsonPath("$.data", hasSize(3)));
    }

    @Test
    void category_anonymous_500_quirk() throws Exception {
        // legacy: no try/catch -> principal lookup dies -> global handler 500
        mockMvc.perform(get("/api/v1/transactions/category/Electricity"))
                .andExpect(status().isInternalServerError())
                // approved deviation: redacted catch-all message (DESIGN-LOCK §4)
                .andExpect(jsonPath("$.error").value("An unexpected error occurred"));
    }

    // --- row 31: GET /search/txn-ref/{txnRefId} ------------------------------

    @Test
    void searchByTxnRef_fullReference_singleRow() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/search/txn-ref/" + TXN_DTH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Transactions found"))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].transactionRefId").value(TXN_DTH));
    }

    @Test
    void searchByTxnRef_partialReference_partialMatch() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/search/txn-ref/TXNTEST")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)));
    }

    @Test
    void searchByTxnRef_anonymous_500_quirk() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/search/txn-ref/" + TXN_DTH))
                .andExpect(status().isInternalServerError());
    }

    // --- row 32: GET /search/request-id/{requestId} --------------------------

    @Test
    void searchByRequestId_singleRow() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/search/request-id/REQTEST002")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Transactions found"))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].requestId").value("REQTEST002"));
    }

    @Test
    void searchByRequestId_anonymous_500_quirk() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/search/request-id/REQTEST002"))
                .andExpect(status().isInternalServerError());
    }
}
