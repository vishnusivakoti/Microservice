package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.service.EncryptionService;
import com.billavenue.bbps.service.RequestIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Slice 8 byte-compat acceptance — the three {@code /api/v2/billavenue}
 * payment routes must produce bodies <b>byte-identical</b> to the live legacy
 * service (captured 2026-12-27 from the legacy container on :8080).
 *
 * <p>Fixtures (all synthetic probe data — no real consumer PII):</p>
 * <ul>
 *   <li>{@code compat/legacy-pay-genreq-req.json} →
 *       {@code compat/legacy-pay-genreq.json} — live legacy
 *       {@code /generate-payment-request} request/response pair;</li>
 *   <li>{@code compat/legacy-pay-success.xml} / {@code legacy-pay-E031.xml} /
 *       {@code legacy-pay-E049.xml} — decrypted CU response XML (from the
 *       legacy log) + {@code *-expected.json} — the legacy HTTP body the
 *       service must produce for it;</li>
 *   <li>{@code compat/legacy-pay-txn-404.json} — live legacy
 *       {@code GET /transactions} body for an anonymous caller.</li>
 * </ul>
 *
 * <p>Flow mirrors the real frontend ({@code billService.ts}): generate →
 * take {@code data} verbatim → POST to {@code /bill-payment} with the
 * upstream mocked (encrypted fixture XML). Zero real BillAvenue calls, zero
 * money moved. Anonymous calls write no {@code bill_payments} row (also
 * asserted — auth-gated save, legacy behavior).</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillPaymentByteCompatTest {

    private static final String GENREQ_URL = "/api/v2/billavenue/generate-payment-request";
    private static final String PAYMENT_URL = "/api/v2/billavenue/bill-payment";
    private static final String TXN_URL = "/api/v2/billavenue/transactions";

    /** Reused fetch requestId — MANDATORY biller (doc line 1552). */
    private static final String FIXTURE_REQUEST_ID = "FIXTURE000000000000000000000001";

    private static final String BILLER_ID = "DELECTRICITY01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EncryptionService encryptionService;

    @Autowired
    private BillAvenueConfig config;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private RestTemplate restTemplate;

    @MockBean
    private RequestIdGenerator requestIdGenerator;

    private static String fixture(final String name) {
        try (InputStream in = BillPaymentByteCompatTest.class
                .getResourceAsStream("/compat/" + name)) {
            if (in == null) {
                throw new IllegalStateException("fixture missing: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("fixture unreadable: " + name, e);
        }
    }

    @BeforeEach
    void seed() {
        cleanTables();
        // Live MDM row (psql 2026-12-27): fetch requirement MANDATORY, adhoc false
        // → generate-payment-request reuses the fetch requestId as paymentRefId.
        jdbcTemplate.update(
                "INSERT INTO biller_info (biller_id, biller_name, biller_category, "
                        + "biller_adhoc, biller_fetch_requirement, created_at) "
                        + "VALUES (?,?,?,?,?,?)",
                BILLER_ID, "Electricity_Dummy", "Electricity", "false", "MANDATORY",
                java.time.LocalDateTime.now());
        // Never called in these flows (paymentRefId is always set) — stubbed so
        // an accidental call fails the byte comparison instead of NPE-ing.
        when(requestIdGenerator.generate()).thenReturn(FIXTURE_REQUEST_ID);
    }

    @AfterEach
    void cleanUp() {
        cleanTables();
    }

    private void cleanTables() {
        // Child first (FK), mirrors BillerInfoByteCompatTest — restores the
        // Flyway*TablesTest "fresh DB = 0 rows" expectations (shared H2).
        jdbcTemplate.update("DELETE FROM bill_payment_input_params");
        jdbcTemplate.update("DELETE FROM bill_payments");
        jdbcTemplate.update("DELETE FROM biller_input_params");
        jdbcTemplate.update("DELETE FROM biller_payment_modes");
        jdbcTemplate.update("DELETE FROM biller_payment_channels");
        jdbcTemplate.update("DELETE FROM biller_info");
    }

    private String postJson(final String url, final String body) throws Exception {
        return mockMvc.perform(post(url)
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** The exact {@code data} the frontend would forward to /bill-payment. */
    private String generatedPaymentBody() throws Exception {
        final String genreqResponse = postJson(GENREQ_URL, fixture("legacy-pay-genreq-req.json"));
        return new ObjectMapper().readTree(genreqResponse).path("data").toString();
    }

    private void upstreamReturnsEncrypted(final String decryptedXml) {
        final String hex = encryptionService.encrypt(decryptedXml,
                config.getWorkingKey(), config.getIv());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(hex));
    }

    // --- POST /generate-payment-request --------------------------------------

    @Test
    void generatePaymentRequest_isByteIdenticalToLiveLegacy() throws Exception {
        final String expected = fixture("legacy-pay-genreq.json");

        final String actual = postJson(GENREQ_URL, fixture("legacy-pay-genreq-req.json"));

        assertEquals(expected, actual,
                "generate-payment-request body must be byte-identical to live legacy");
        // MANDATORY fetch → paymentRefId = fetch requestId, generator untouched.
        verify(requestIdGenerator, never()).generate();
    }

    // --- POST /bill-payment (three captured CU responses) ---------------------

    private void assertPaymentByteIdentical(final String expectedFixture,
                                            final String xmlFixture) throws Exception {
        final String expected = fixture(expectedFixture);
        final String paymentBody = generatedPaymentBody();
        upstreamReturnsEncrypted(fixture(xmlFixture));

        final String actual = postJson(PAYMENT_URL, paymentBody);

        assertEquals(expected, actual,
                xmlFixture + " must map to a body byte-identical to live legacy");
        verify(requestIdGenerator, never()).generate();
    }

    @Test
    void billPayment_success_isByteIdenticalToLiveLegacy() throws Exception {
        assertPaymentByteIdentical("legacy-pay-success-expected.json",
                "legacy-pay-success.xml");
    }

    @Test
    void billPayment_e031_isByteIdenticalToLiveLegacy() throws Exception {
        assertPaymentByteIdentical("legacy-pay-E031-expected.json",
                "legacy-pay-E031.xml");
    }

    @Test
    void billPayment_e049_isByteIdenticalToLiveLegacy() throws Exception {
        // The CU's own <requestId> in this XML is overwritten with the id we
        // sent (legacy behavior) — the expected body carries ours.
        assertPaymentByteIdentical("legacy-pay-E049-expected.json",
                "legacy-pay-E049.xml");
    }

    // --- Outbound wire contract (doc lines 1534+, form + XML order) ----------

    @Test
    void billPayment_postsExactFormFields_andPropOrderedXml() throws Exception {
        final String paymentBody = generatedPaymentBody();
        upstreamReturnsEncrypted(fixture("legacy-pay-success.xml"));

        postJson(PAYMENT_URL, paymentBody);

        final ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        final ArgumentCaptor<HttpEntity<MultiValueMap<String, String>>> entityCaptor =
                ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), entityCaptor.capture(),
                eq(String.class));

        assertEquals(config.getBaseUrl() + config.getEndpoints().getBillPayment(),
                urlCaptor.getValue(),
                "URL = base + endpoint, no query string (doc wire contract)");

        final MultiValueMap<String, String> form = entityCaptor.getValue().getBody();
        assertEquals(List.of("accessCode", "encRequest", "requestId", "ver", "instituteId"),
                new ArrayList<>(form.keySet()),
                "form fields and their order are the wire contract");
        assertEquals(config.getAccessCode(), form.getFirst("accessCode"));
        assertEquals(FIXTURE_REQUEST_ID, form.getFirst("requestId"),
                "transport id = paymentRefId (same id every retry)");
        assertEquals("1.0", form.getFirst("ver"));
        assertEquals(config.getInstituteId(), form.getFirst("instituteId"));

        // encRequest decrypts to XML in the @XmlType propOrder contract
        // (null fields are omitted by JAXB — legacy parity, e.g. planDetails).
        final String xml = encryptionService.decrypt(form.getFirst("encRequest"),
                config.getWorkingKey(), config.getIv());
        int previous = -1;
        for (final String element : new String[] {
                "agentId", "billerAdhoc", "agentDeviceInfo", "customerInfo", "billerId",
                "inputParams", "billerResponse", "additionalInfo", "planDetails",
                "paymentRefId", "amountInfo", "paymentMethod", "paymentInfo" }) {
            final int index = xml.indexOf("<" + element + ">");
            if (index < 0) {
                continue;
            }
            assertTrue(index > previous,
                    "<" + element + "> out of propOrder sequence in: " + xml);
            previous = index;
        }
        assertTrue(xml.contains("<paymentRefId>" + FIXTURE_REQUEST_ID + "</paymentRefId>"),
                "paymentRefId tag always present (doc line 997): " + xml);
    }

    // --- GET /transactions -----------------------------------------------------

    @Test
    void getTransactions_anonymous_isByteIdentical404() throws Exception {
        // Anonymous auth counts as authenticated → user lookup misses → 404
        // (verified live 2026-12-27).
        final String expected = fixture("legacy-pay-txn-404.json");

        final String actual = mockMvc.perform(get(TXN_URL))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertEquals(expected, actual,
                "anonymous /transactions body must be byte-identical to live legacy");
    }

    // --- Auth-gated audit save (legacy behavior) --------------------------------

    @Test
    void anonymousPayment_writesNoAuditRow() throws Exception {
        final Integer before = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_payments", Integer.class);

        final String paymentBody = generatedPaymentBody();
        upstreamReturnsEncrypted(fixture("legacy-pay-success.xml"));
        postJson(PAYMENT_URL, paymentBody);

        final Integer after = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_payments", Integer.class);
        assertEquals(before, after,
                "anonymous payments must not write bill_payments rows (legacy behavior)");
        assertEquals(0, after, "fresh test DB starts empty");
    }
}
