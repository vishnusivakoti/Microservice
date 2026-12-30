package com.billavenue.bbps.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway V6 contract test: the {@code complaint_dispositions} reference table
 * must exist with exactly the 8 dispositions of the sole coding reference,
 * BBPS v2.8.5 "Complaint Disposition" table (doc lines 3010–3043) — codes,
 * names, parent groups and doc order. Booting the context additionally proves
 * {@code ddl-auto=validate} accepts the {@link
 * com.billavenue.bbps.entity.ComplaintDisposition} mapping.
 *
 * <p>These strings are the wire contract for the register request: only the
 * Disposition <b>Name</b> may ever be sent (doc 3011–3012 forbids code and
 * parent in the request).</p>
 */
@SpringBootTest
class FlywayComplaintDispositionsTest {

    /** Doc 3016–3043: {code, name} in table order. */
    private static final String[][] DOC_ROWS = {
        {"D11", "Transaction Successful, Amount Debited but services not received"},
        {"D12", "Transaction Successful, Amount Debited but Service Disconnected or Service Stopped"},
        {"D13", "Transaction Successful, Amount Debited but LPSC Late Payment Surcharge Charges add in next bill"},
        {"D21", "Erroneously paid in wrong account"},
        {"D22", "Duplicate Payment"},
        {"D23", "Erroneously paid the wrong amount"},
        {"D31", "Payment information not received from Biller or Delay in receiving payment information from the Biller"},
        {"D32", "Bill Paid but Amount not adjusted or still showing due amount"},
    };

    /** Doc 3017–3021 — parent of D11/D12/D13. */
    private static final String PARENT_1 =
            "Transaction Successful, Amount Debited but service not received by the customer "
            + "or service disconnected or service stopped or LPSC levied by Biller.";

    /** Doc 3030–3033 — parent of D21/D22/D23. */
    private static final String PARENT_2 =
            "Erroneously paid in wrong account, Duplicate payment initiated, "
            + "erroneously paid the wrong amount.";

    /** Doc 3036–3042 — parent of D31/D32. */
    private static final String PARENT_3 =
            "Payment information not received or Delay in receiving payment information "
            + "from the Biller.";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<String> columnsOf(final String table) {
        return jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = ? ORDER BY column_name",
                String.class, table);
    }

    @Test
    void table_existsWithExpectedColumns() {
        List<String> cols = columnsOf("complaint_dispositions");

        assertEquals(5, cols.size(), "unexpected column set: " + cols);
        assertTrue(cols.contains("id"), "id missing: " + cols);
        assertTrue(cols.contains("code"), "code missing");
        assertTrue(cols.contains("disposition_name"), "disposition_name missing");
        assertTrue(cols.contains("parent_disposition"), "parent_disposition missing");
        assertTrue(cols.contains("sort_order"), "sort_order missing");
    }

    @Test
    void codeIsUnique_perDocTable() {
        // live DDL: complaint_dispositions_code_key UNIQUE (code)
        final Integer dupes = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM (SELECT code FROM complaint_dispositions "
                        + "GROUP BY code HAVING count(*) > 1) d",
                Integer.class);
        assertEquals(0, dupes, "duplicate disposition codes found");
    }

    @Test
    void exactly8Rows_inDocOrder_withExactDocNames() {
        final List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT code, disposition_name FROM complaint_dispositions "
                        + "ORDER BY sort_order");

        assertEquals(8, rows.size(), "expected exactly 8 dispositions: " + rows);
        for (int i = 0; i < DOC_ROWS.length; i++) {
            assertEquals(DOC_ROWS[i][0], rows.get(i).get("code"),
                    "code mismatch at position " + i);
            assertEquals(DOC_ROWS[i][1], rows.get(i).get("disposition_name"),
                    "name mismatch for " + DOC_ROWS[i][0]);
        }
    }

    @Test
    void parentGroups_matchDoc() {
        final List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT code, parent_disposition FROM complaint_dispositions "
                        + "ORDER BY sort_order");

        assertEquals(8, rows.size());
        assertEquals(PARENT_1, rows.get(0).get("parent_disposition"), "D11 parent");
        assertEquals(PARENT_1, rows.get(1).get("parent_disposition"), "D12 parent");
        assertEquals(PARENT_1, rows.get(2).get("parent_disposition"), "D13 parent");
        assertEquals(PARENT_2, rows.get(3).get("parent_disposition"), "D21 parent");
        assertEquals(PARENT_2, rows.get(4).get("parent_disposition"), "D22 parent");
        assertEquals(PARENT_2, rows.get(5).get("parent_disposition"), "D23 parent");
        assertEquals(PARENT_3, rows.get(6).get("parent_disposition"), "D31 parent");
        assertEquals(PARENT_3, rows.get(7).get("parent_disposition"), "D32 parent");
    }

    @Test
    void sortOrder_is1to8() {
        final List<Integer> orders = jdbcTemplate.queryForList(
                "SELECT sort_order FROM complaint_dispositions ORDER BY sort_order",
                Integer.class);
        assertEquals(8, orders.size());
        for (int i = 0; i < 8; i++) {
            assertEquals(i + 1, orders.get(i), "sort_order must be 1..8 in order");
        }
        assertNotNull(orders);
    }
}
