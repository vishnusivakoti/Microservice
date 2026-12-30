package com.billavenue.bbps.exception;

/**
 * Bill-fetch gate (user decision 2026-12-27): the requested biller is cached
 * with {@code billerFetchRequirement = NOT_SUPPORTED} (doc 700), so no fetch
 * is attempted — payment-only billers (e.g. DUMMY0000DIG05) go straight to
 * {@code POST /bill-payment}.
 *
 * <p>Extends {@link BillAvenueException} → mapped by the global handler to
 * <b>HTTP 400</b> with {@code message == error} (the same contract every
 * other bill-fetch failure already uses — the controller has no try/catch).
 * Billers that are <b>not cached</b> are never gated: the CU enforces
 * upstream, which keeps the byte-compat VE006 fast-fail path intact.</p>
 */
public class BillFetchNotSupportedException extends BillAvenueException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message error text surfaced to the caller
     */
    public BillFetchNotSupportedException(final String message) {
        super(message);
    }
}
