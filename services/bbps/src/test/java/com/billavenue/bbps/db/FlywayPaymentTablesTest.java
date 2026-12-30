package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V4 contract test: the payment audit tables (bill_payments +
 * bill_payment_input_params) must exist with the legacy column set on a fresh
 * database (H2 test DB is built from V1+V2+V3+V4 only). Booting the context
 * additionally proves {@code ddl-auto=validate} accepts the JPA mapping
 * against this schema. On production these tables already exist (26 historical
 * rows in {@code bbpsdb}) — V4 is {@code CREATE TABLE IF NOT EXISTS} (no-op
 * there), and the legacy constraint names are preserved verbatim.
 */
@SpringBootTest
class FlywayPaymentTablesTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void billPayments_existsWithLegacyColumns() {
        List<String> cols = columnsOf("bill_payments");

        assertTrue(cols.contains("id"), "id missing: " + cols);
        assertTrue(cols.contains("user_id"), "user_id FK missing");
        assertTrue(cols.contains("biller_id"), "biller_id missing");
        assertTrue(cols.contains("biller_name"), "biller_name missing");
        assertTrue(cols.contains("response_code"), "response_code missing");
        assertTrue(cols.contains("response_reason"), "response_reason missing");
        assertTrue(cols.contains("txn_ref_id"), "txn_ref_id missing");
        assertTrue(cols.contains("approval_ref_number"), "approval_ref_number missing");
        assertTrue(cols.contains("txn_resp_type"), "txn_resp_type missing");
        assertTrue(cols.contains("request_id"), "request_id missing");
        assertTrue(cols.contains("cust_conv_fee"), "cust_conv_fee missing");
        assertTrue(cols.contains("resp_amount"), "resp_amount missing");
        assertTrue(cols.contains("resp_bill_date"), "resp_bill_date missing");
        assertTrue(cols.contains("resp_bill_number"), "resp_bill_number missing");
        assertTrue(cols.contains("resp_customer_name"), "resp_customer_name missing");
        assertTrue(cols.contains("customer_mobile"), "customer_mobile missing");
        assertTrue(cols.contains("payment_mode"), "payment_mode missing");
        assertTrue(cols.contains("raw_request"), "raw XML request column missing");
        assertTrue(cols.contains("raw_response"), "raw XML response column missing");
        assertTrue(cols.contains("created_at"), "created_at missing");
    }

    @Test
    void childTable_existsWithLegacyColumns() {
        List<String> params = columnsOf("bill_payment_input_params");
        assertTrue(params.contains("bill_payment_id"), "FK column missing: " + params);
        assertTrue(params.contains("param_name"), "param_name missing");
        assertTrue(params.contains("param_value"), "param_value missing");
    }

    @Test
    void txnRefId_isUnique_duplicateInsertFails() {
        // Legacy DDL: UNIQUE constraint uk_iqjaps3lg61cahassoelskog1 (txn_ref_id).
        // Two payments can never share a txn ref — the idempotency backstop.
        // bill_payments.user_id is NOT NULL + FK → probe user first.
        jdbcTemplate.update(
                "INSERT INTO users (active, created_at, email, encrypted_aadhaar, "
                        + "encrypted_pan, name, password, phone_number, role) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)",
                true, java.time.LocalDateTime.now(), "uk-probe@test.local",
                "X", "X", "UK Probe", "X", "9999999990", "USER");
        final Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "uk-probe@test.local");

        jdbcTemplate.update(
                "INSERT INTO bill_payments (user_id, biller_id, response_code, "
                        + "txn_ref_id, request_id, created_at) VALUES (?,?,?,?,?,?)",
                userId, "DELECTRICITY01", "000", "UK-PROBE-0001", "REQ-PROBE-0001",
                java.time.LocalDateTime.now());

        boolean duplicateRejected = false;
        try {
            jdbcTemplate.update(
                    "INSERT INTO bill_payments (user_id, biller_id, response_code, "
                            + "txn_ref_id, request_id, created_at) VALUES (?,?,?,?,?,?)",
                    userId, "DELECTRICITY01", "000", "UK-PROBE-0001", "REQ-PROBE-0002",
                    java.time.LocalDateTime.now());
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            duplicateRejected = true;
        } finally {
            jdbcTemplate.update("DELETE FROM bill_payments WHERE txn_ref_id = ?",
                    "UK-PROBE-0001");
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", "uk-probe@test.local");
        }
        assertTrue(duplicateRejected, "duplicate txn_ref_id must violate the unique constraint");
    }

    @Test
    void tables_areQueryable_andEmptyOnFreshDatabase() {
        assertEquals(0, count("bill_payments"));
        assertEquals(0, count("bill_payment_input_params"));
    }

    private Integer count(final String table) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table, Integer.class);
    }
}
