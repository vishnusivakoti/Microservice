package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V2 contract test: the biller cache tables (biller_info +
 * biller_input_params / biller_payment_modes / biller_payment_channels) must
 * exist with the legacy column set on a fresh database (H2 test DB is built
 * from V1+V2 only). Booting the context at all additionally proves that
 * {@code ddl-auto=validate} accepts the JPA mapping against this schema.
 */
@SpringBootTest
class FlywayBillerTablesTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void billerInfo_existsWithLegacyColumns() {
        List<String> cols = columnsOf("biller_info");

        assertTrue(cols.contains("biller_id"), "biller_id missing: " + cols);
        assertTrue(cols.contains("biller_name"), "biller_name missing: " + cols);
        assertTrue(cols.contains("biller_alias_name"));
        assertTrue(cols.contains("biller_category"));
        assertTrue(cols.contains("biller_fetch_requirement"));
        assertTrue(cols.contains("support_pending_status"), "boolean column missing");
        assertTrue(cols.contains("support_deemed"), "boolean column missing");
        assertTrue(cols.contains("biller_additional_info"), "TEXT column missing");
        assertTrue(cols.contains("raw_response"), "raw XML column missing");
        assertTrue(cols.contains("created_at"), "created_at missing");
        assertTrue(cols.contains("updated_at"), "updated_at missing");
    }

    @Test
    void childTables_exist() {
        assertTrue(columnsOf("biller_input_params").contains("param_name"));
        assertTrue(columnsOf("biller_payment_modes").contains("payment_mode_name"));
        assertTrue(columnsOf("biller_payment_channels").contains("payment_channel_name"));
    }

    @Test
    void tables_areQueryable_andEmptyOnFreshDatabase() {
        Integer billers = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM biller_info", Integer.class);
        Integer params = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM biller_input_params", Integer.class);
        Integer modes = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM biller_payment_modes", Integer.class);
        Integer channels = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM biller_payment_channels", Integer.class);

        assertEquals(0, billers);
        assertEquals(0, params);
        assertEquals(0, modes);
        assertEquals(0, channels);
    }
}
