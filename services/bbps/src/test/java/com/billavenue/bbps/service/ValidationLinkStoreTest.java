package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ValidationLinkStore} — the server-side
 * validation→payment requestId link (E136 fix, live-proven 2026-12-28:
 * fresh id → E136 "Bill Validation not been called"; validation's id →
 * accepted, 999 Awaited).
 */
class ValidationLinkStoreTest {

    private static final String AGENT = "CC01CC01513515340681";
    private static final String BILLER = "PREP00000NAT8K";
    private static final String SIG = "Prepaid Meter Number=12345678";
    private static final String REQ_ID = "XHDZ1T9RG5G36A348CYDIXQCIQZ63621144";

    @Test
    void rememberFind_roundTrip_andContextMismatch() {
        final ValidationLinkStore store = new ValidationLinkStore();
        store.remember(AGENT, BILLER, SIG, REQ_ID);

        assertEquals(REQ_ID, store.find(AGENT, BILLER, SIG));
        assertNull(store.find("OTHERAGENT00000000001", BILLER, SIG),
                "a different agent must not inherit the link");
        assertNull(store.find(AGENT, "OTHERBILER0001", SIG),
                "a different biller must not inherit the link");
        assertNull(store.find(AGENT, BILLER, "Prepaid Meter Number=999"),
                "different inputs must not inherit the link");
    }

    @Test
    void find_returnsNullAfterTtl_expiry() throws InterruptedException {
        final ValidationLinkStore store = new ValidationLinkStore(5L);
        store.remember(AGENT, BILLER, SIG, REQ_ID);

        assertEquals(REQ_ID, store.find(AGENT, BILLER, SIG));
        Thread.sleep(15);
        assertNull(store.find(AGENT, BILLER, SIG), "links must expire with the TTL");
    }

    @Test
    void signature_nullListIsEmpty_otherwiseNameValueJoined() {
        assertEquals("", ValidationLinkStore.<String>signature(null, s -> s, s -> s));
        assertEquals("a=1&b=2", ValidationLinkStore.signature(
                List.of("a", "b"), s -> s, s -> "a".equals(s) ? "1" : "2"));
    }

    @Test
    void remember_overwritesSameContext_withLatestRequestId() {
        final ValidationLinkStore store = new ValidationLinkStore();
        store.remember(AGENT, BILLER, SIG, REQ_ID);
        store.remember(AGENT, BILLER, SIG, "SECOND00000000000000000000000002");

        assertEquals("SECOND00000000000000000000000002", store.find(AGENT, BILLER, SIG),
                "re-validating must refresh the link");
    }
}
