package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V5 contract test: the {@code complaints} table must exist with the
 * live column set on a fresh database (H2 test DB is built from V1–V5 only).
 * Booting the context additionally proves {@code ddl-auto=validate} accepts
 * the JPA mapping against this schema. On production the table already exists
 * (legacy ddl-auto created it — 0 rows, {@code complaints_pkey},
 * {@code complaints_status_check}, verified via psql 2026-12-27) — V5 is
 * {@code CREATE TABLE IF NOT EXISTS} (no-op there).
 */
@SpringBootTest
class FlywayComplaintsTableTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void complaints_existsWithLiveColumns() {
        List<String> cols = columnsOf("complaints");

        assertEquals(12, cols.size(), "unexpected column set: " + cols);
        assertTrue(cols.contains("id"), "id missing: " + cols);
        assertTrue(cols.contains("complaint_id"), "complaint_id missing");
        assertTrue(cols.contains("complaint_type"), "complaint_type missing");
        assertTrue(cols.contains("txn_ref_id"), "txn_ref_id missing");
        assertTrue(cols.contains("complaint_desc"), "complaint_desc missing");
        assertTrue(cols.contains("complaint_disposition"), "complaint_disposition missing");
        assertTrue(cols.contains("customer_mobile"), "customer_mobile missing");
        assertTrue(cols.contains("from_date"), "from_date missing");
        assertTrue(cols.contains("to_date"), "to_date missing");
        assertTrue(cols.contains("status"), "status missing");
        assertTrue(cols.contains("created_at"), "created_at missing");
        assertTrue(cols.contains("updated_at"), "updated_at missing");
    }

    @Test
    void complaints_statusCheckConstraint_present() {
        // live DDL: complaints_status_check CHECK (PENDING|RESOLVED)
        final Integer checks = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.check_constraints "
                        + "WHERE constraint_name = 'complaints_status_check'",
                Integer.class);
        assertEquals(1, checks, "complaints_status_check missing");
    }

    @Test
    void statusValue_rejectsUnknownEnum() {
        boolean rejected = false;
        try {
            jdbcTemplate.update(
                    "INSERT INTO complaints (complaint_id, status, created_at, updated_at) "
                            + "VALUES (?,?,?,?)",
                    "CHK-PROBE", "NOT_A_STATUS",
                    java.time.LocalDateTime.now(), java.time.LocalDateTime.now());
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            rejected = true;
        } finally {
            jdbcTemplate.update("DELETE FROM complaints WHERE complaint_id = 'CHK-PROBE'");
        }
        assertTrue(rejected, "CHECK constraint must reject unknown status values");
    }

    @Test
    void table_isEmptyOnFreshDatabase() {
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM complaints", Integer.class));
    }
}
