package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V3 contract test: the bill-fetch audit tables (bill_fetch +
 * bill_fetch_input_params + biller_response) must exist with the legacy
 * column set on a fresh database (H2 test DB is built from V1+V2+V3 only).
 * Booting the context additionally proves {@code ddl-auto=validate} accepts
 * the JPA mapping against this schema. On production these tables already
 * exist — V3 is {@code CREATE TABLE IF NOT EXISTS} (no-op there).
 */
@SpringBootTest
class FlywayBillFetchTablesTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void billFetch_existsWithLegacyColumns() {
        List<String> cols = columnsOf("bill_fetch");

        assertTrue(cols.contains("id"), "id missing: " + cols);
        assertTrue(cols.contains("user_id"), "user_id FK missing");
        assertTrue(cols.contains("biller_id"), "biller_id missing");
        assertTrue(cols.contains("biller_name"), "biller_name missing");
        assertTrue(cols.contains("response_code"), "response_code missing");
        assertTrue(cols.contains("request_id"), "request_id missing");
        assertTrue(cols.contains("additional_info"), "TEXT column missing");
        assertTrue(cols.contains("raw_response"), "raw XML column missing");
        assertTrue(cols.contains("created_at"), "created_at missing");
    }

    @Test
    void childTables_existWithLegacyColumns() {
        List<String> params = columnsOf("bill_fetch_input_params");
        assertTrue(params.contains("bill_fetch_id"), "FK column missing: " + params);
        assertTrue(params.contains("param_name"));
        assertTrue(params.contains("param_value"));

        List<String> billerResponse = columnsOf("biller_response");
        assertTrue(billerResponse.contains("bill_fetch_id"),
                "FK column missing: " + billerResponse);
        assertTrue(billerResponse.contains("bill_amount"), "NOT NULL column missing");
        assertTrue(billerResponse.contains("amount_options"), "TEXT column missing");
        assertTrue(billerResponse.contains("bill_number"));
        assertTrue(billerResponse.contains("due_date"));
    }

    @Test
    void tables_areQueryable_andEmptyOnFreshDatabase() {
        assertEquals(0, count("bill_fetch"));
        assertEquals(0, count("bill_fetch_input_params"));
        assertEquals(0, count("biller_response"));
    }

    private Integer count(final String table) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table, Integer.class);
    }
}
