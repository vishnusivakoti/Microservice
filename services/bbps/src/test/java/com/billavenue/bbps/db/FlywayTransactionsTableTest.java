package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V8 contract test: the {@code transactions} table must exist with the
 * live column set on a fresh database (H2 test DB is built from V1–V8 only).
 * Booting the context additionally proves {@code ddl-auto=validate} accepts
 * the new {@code Transaction} JPA mapping against this schema. On production
 * the table already exists (legacy ddl-auto created it — 0 rows,
 * {@code transactions_pkey} only, NOT in flyway history, verified via psql
 * 2026-12-29) — V8 is {@code CREATE TABLE IF NOT EXISTS} (no-op there).
 */
@SpringBootTest
class FlywayTransactionsTableTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void transactions_existsWithLiveColumns() {
        List<String> cols = columnsOf("transactions");

        assertEquals(17, cols.size(), "unexpected column set: " + cols);
        assertTrue(cols.contains("id"), "id missing: " + cols);
        assertTrue(cols.contains("user_id"), "user_id missing");
        assertTrue(cols.contains("biller_id"), "biller_id missing");
        assertTrue(cols.contains("biller_name"), "biller_name missing");
        assertTrue(cols.contains("transaction_ref_id"), "transaction_ref_id missing");
        assertTrue(cols.contains("request_id"), "request_id missing");
        assertTrue(cols.contains("amount"), "amount missing");
        assertTrue(cols.contains("customer_mobile"), "customer_mobile missing");
        assertTrue(cols.contains("consumer_number"), "consumer_number missing");
        assertTrue(cols.contains("bill_number"), "bill_number missing");
        assertTrue(cols.contains("payment_mode"), "payment_mode missing");
        assertTrue(cols.contains("payment_channel"), "payment_channel missing");
        assertTrue(cols.contains("status"), "status missing");
        assertTrue(cols.contains("response_code"), "response_code missing");
        assertTrue(cols.contains("response_message"), "response_message missing");
        assertTrue(cols.contains("transaction_date"), "transaction_date missing");
        assertTrue(cols.contains("payment_response"), "payment_response missing");
    }

    @Test
    void table_isEmptyOnFreshDatabase() {
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM transactions", Integer.class));
    }
}
