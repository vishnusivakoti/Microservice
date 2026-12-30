package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Slice 2 byte-compat acceptance: our cache-hit pipeline (raw XML from the
 * biller_info table → JAXB parse → Jackson serialize) must produce output
 * <b>byte-identical</b> to the live legacy service.
 *
 * <p>Fixtures (captured 2026-12-26, no PII — biller catalog data only):</p>
 * <ul>
 *   <li>{@code compat/legacy-raw-DELECTRICITY01.xml} — the real
 *       {@code raw_response} column from the production {@code bbpsdb}
 *       (written by the legacy app itself);</li>
 *   <li>{@code compat/legacy-live-single-DELECTRICITY01.json} — live response
 *       body of {@code GET /api/v1/billavenue/biller-info/DELECTRICITY01}
 *       (legacy in the {@code bbps:phase0} container, via ind1ape.com);</li>
 *   <li>{@code compat/legacy-live-all.json} — live body of
 *       {@code GET /api/v1/billavenue/biller-info/all} (all 6 cached billers).</li>
 * </ul>
 *
 * <p>All calls are cache hits → zero BillAvenue MDM quota consumed.</p>
 *
 * <p><b>One sanctioned deviation</b> (remediation guide §5/P1, user decision
 * 2026-12-30): {@code interchangeFeeCCF1} is serialised as the doc's
 * structured fee object instead of legacy's whitespace string. The fixtures
 * stay untouched faithful captures; the test rewrites that single value on
 * the expectation side and a dedicated test pins the object shape.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillerInfoByteCompatTest {

    private static final String BILLER_ID = "DELECTRICITY01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static String fixture(final String name) throws IOException {
        try (InputStream in = BillerInfoByteCompatTest.class
                .getResourceAsStream("/compat/" + name)) {
            if (in == null) {
                throw new IOException("fixture missing: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @BeforeEach
    void seed() throws IOException {
        jdbcTemplate.update("DELETE FROM biller_input_params");
        jdbcTemplate.update("DELETE FROM biller_payment_modes");
        jdbcTemplate.update("DELETE FROM biller_payment_channels");
        jdbcTemplate.update("DELETE FROM biller_info");

        // The real legacy-cached biller with its real raw_response XML — this
        // row doubles as the DELECTRICITY01 summary row (biller_id is the PK).
        jdbcTemplate.update(
                "INSERT INTO biller_info (biller_id, biller_name, biller_category, "
                        + "biller_alias_name, created_at, raw_response) VALUES (?,?,?,?,?,?)",
                BILLER_ID, "Electricity_Dummy", "Electricity", "Electricity_Dummy",
                java.time.LocalDateTime.now(), fixture("legacy-raw-DELECTRICITY01.xml"));
        insertParams(BILLER_ID, new String[][] {
                {"CustomerId", "ALPHANUMERIC", "false", "1", "30"}
        });

        // Remaining 5 cached billers + input params in the exact legacy /all
        // order (from legacy-live-all.json) for the list endpoint.
        insert("OU12BB500NATDH", "Bank of Test - Fastag test", "Fastag",
                "Vehicle Registration Number", "ALPHANUMERIC", "false", "7", "10");
        insert("DUMGI0000NAT01", "Dummy General Insurance", "Insurance",
                "Policy Number", "ALPHANUMERIC", "false", "0", "20");
        insertMulti("BAPL00000GAS01", "BillAvenue Petroleum Dummy Corporation", "LPG Gas",
                new String[][] {
                        {"Consumer Number", "NUMERIC", "true", "1", "8"},
                        {"Distributor ID", "NUMERIC", "true", "8", "8"},
                        {"Mobile Number", "NUMERIC", "true", "10", "10"},
                        {"Unique Consumer ID", "NUMERIC", "true", "17", "17"}
                });
        insert("DLOANREP000001", "Dummy Biller", "Loan Repayment",
                "AccNum", "NUMERIC", "true", "14", "14");
        insert("DUMMYFASTAG001", "dummy biller fastag", "Fastag",
                "Vehicle Number", "ALPHANUMERIC", "false", "10", "12");
    }

    @AfterEach
    void cleanUp() {
        // Restore FlywayBillerTablesTest's "fresh DB" expectations (shared H2).
        jdbcTemplate.update("DELETE FROM biller_input_params");
        jdbcTemplate.update("DELETE FROM biller_payment_modes");
        jdbcTemplate.update("DELETE FROM biller_payment_channels");
        jdbcTemplate.update("DELETE FROM biller_info");
    }

    private void insert(final String id, final String name, final String category,
                        final String... param) {
        insertMulti(id, name, category, new String[][] {param});
    }

    private void insertMulti(final String id, final String name, final String category,
                             final String[][] params) {
        jdbcTemplate.update(
                "INSERT INTO biller_info (biller_id, biller_name, biller_category, created_at) "
                        + "VALUES (?,?,?,?)",
                id, name, category, java.time.LocalDateTime.now());
        insertParams(id, params);
    }

    private void insertParams(final String id, final String[][] params) {
        for (String[] p : params) {
            jdbcTemplate.update(
                    "INSERT INTO biller_input_params (biller_id, param_name, data_type, "
                            + "is_optional, min_length, max_length) VALUES (?,?,?,?,?,?)",
                    id, p[0], p[1], p[2], p[3], p[4]);
        }
    }

    private String fetch(final String url) throws Exception {
        return mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // --- Byte-compat assertions ---------------------------------------------

    @Test
    void singleBillerResponse_isByteIdenticalToLiveLegacy() throws Exception {
        String expected = fixture("legacy-live-single-DELECTRICITY01.json");
        // Deliberate, user-approved deviation (remediation guide §5/P1,
        // 2026-12-30): legacy typed interchangeFeeCCF1 as a String, so the
        // six fee values were collapsed to the block's indentation text
        // ("\n        "). We keep the structured fee object the doc
        // specifies (Ccf1!G4 / BillerInfoResponse.InterchangeFeeCCF1);
        // every other byte of the live capture must still match.
        expected = expected.replaceFirst(
                "\"interchangeFeeCCF1\":\"\\\\n *\"",
                "\"interchangeFeeCCF1\":{\"feeCode\":\"CCF1\","
                        + "\"feeDirection\":\"C2B\",\"flatFee\":\"0\","
                        + "\"percentFee\":\"0.00\",\"feeMinAmt\":\"1\","
                        + "\"feeMaxAmt\":\"2147483647\"}");
        String actual = fetch("/api/v1/billavenue/biller-info/" + BILLER_ID);

        assertEquals(expected, actual,
                "single-biller body must be byte-identical to live legacy "
                        + "(except the structured interchangeFeeCCF1)");
    }

    @Test
    void singleBillerResponse_feeBlockIsStructuredWithAllSixDocFields()
            throws Exception {
        // remediation guide §5 regression: all six STAT-style fee fields
        // survive JAXB parse + Jackson serialisation, as strings (no
        // decimal re-typing), in the doc's field order
        final String actual = fetch("/api/v1/billavenue/biller-info/" + BILLER_ID);

        assertTrue(actual.contains("\"interchangeFeeCCF1\":{\"feeCode\":\"CCF1\","
                        + "\"feeDirection\":\"C2B\",\"flatFee\":\"0\","
                        + "\"percentFee\":\"0.00\",\"feeMinAmt\":\"1\","
                        + "\"feeMaxAmt\":\"2147483647\"}"),
                "fee block must be the structured object with all six fields: "
                        + actual.substring(Math.max(0,
                                actual.indexOf("interchangeFeeCCF1") - 20)));
    }

    @Test
    void allBillersResponse_isByteIdenticalToLiveLegacy() throws Exception {
        String expected = fixture("legacy-live-all.json");
        String actual = fetch("/api/v1/billavenue/biller-info/all");

        assertEquals(expected, actual,
                "all-billers body must be byte-identical to live legacy");
    }

    @Test
    void singleBillerResponse_fieldOrderMatchesLegacyDeclarationOrder() throws Exception {
        String actual = fetch("/api/v1/billavenue/biller-info/" + BILLER_ID);

        // Envelope key order + representative DTO key order (legacy declaration
        // order): success,message,data,...,error  /  responseCode,biller,...
        org.junit.jupiter.api.Assertions.assertTrue(
                actual.startsWith("{\"success\":true,\"message\":\"Biller information "
                        + "retrieved successfully\",\"data\":{\"responseCode\":\"000\","
                        + "\"biller\":[{\"billerId\":\"DELECTRICITY01\","),
                "envelope/field order drifted from legacy: "
                        + actual.substring(0, Math.min(200, actual.length())));
        org.junit.jupiter.api.Assertions.assertTrue(
                actual.endsWith("],\"errorInfo\":null},\"error\":null}"),
                "tail must end errorInfo:null...,error:null — got tail: "
                        + actual.substring(Math.max(0, actual.length() - 80)));
    }
}
