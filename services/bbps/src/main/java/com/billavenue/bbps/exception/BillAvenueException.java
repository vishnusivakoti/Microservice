package com.billavenue.bbps.exception;

/**
 * Business-rule violation mapped to HTTP 400 with an
 * {@code ApiResponse.error(message)} body by {@link GlobalExceptionHandler} —
 * legacy-identical ({@code com.OneIndiaPay.exception.BillAvenueException}).
 */
public class BillAvenueException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message error text surfaced to the caller
     */
    public BillAvenueException(final String message) {
        super(message);
    }

    /**
     * @param message error text surfaced to the caller
     * @param cause   underlying cause (logged, not surfaced)
     */
    public BillAvenueException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
