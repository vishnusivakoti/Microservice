package com.billavenue.bbps.exception;

/**
 * Bill-validation gate (user decision 2026-12-27): the requested biller is
 * cached with {@code billerSupportBillValidation = NOT_SUPPORTED} (doc
 * 706–710), so no upstream validation call is made.
 *
 * <p>Extends {@link BillAvenueException} → mapped by the global handler to
 * <b>HTTP 400</b> with {@code message == error}. It deliberately bypasses
 * {@code BillValidationController}'s legacy 200-on-error catch (the
 * controller rethrows this type first): the 200 quirk stays for CU/upstream
 * failures — byte-compat — while this client-input rejection uses the
 * standard 400 contract (user decision 2026-12-27). Billers that are
 * <b>not cached</b> are never gated (the CU's VE006 fast-fail path stays
 * byte-identical).</p>
 */
public class BillValidationNotSupportedException extends BillAvenueException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message error text surfaced to the caller
     */
    public BillValidationNotSupportedException(final String message) {
        super(message);
    }
}
