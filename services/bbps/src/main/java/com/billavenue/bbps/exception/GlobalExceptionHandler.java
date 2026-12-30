package com.billavenue.bbps.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import com.billavenue.bbps.common.ApiResponse;

import jakarta.validation.ConstraintViolationException;

/**
 * Global exception handling.
 *
 * <p>Legacy-identical mappings (byte-compat, DESIGN-LOCK §3.7):
 * {@link BillAvenueException} → 400, {@link ConstraintViolationException}
 * (path/method validation) → 400 {@code "Validation failed: …"}, upstream
 * {@link HttpClientErrorException} → status passthrough, upstream
 * {@link HttpServerErrorException} → 500.</p>
 *
 * <p><b>Approved deviations 🔧</b> (DESIGN-LOCK §4): body-validation failures
 * ({@link MethodArgumentNotValidException}) and malformed JSON
 * ({@link HttpMessageNotReadableException}) return <b>400</b> instead of the
 * legacy catch-all 500; the catch-all no longer echoes {@code ex.getMessage()}
 * to callers — the full detail goes to the log only.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BillAvenueException.class)
    public ResponseEntity<ApiResponse<Object>> handleBillAvenueException(final BillAvenueException ex) {
        log.error("BillAvenue Exception: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleConstraintViolation(final ConstraintViolationException ex) {
        log.error("Constraint violation: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Validation failed: " + ex.getMessage()));
    }

    /**
     * 🔧 Deviation: legacy returned 500 here (no handler → catch-all won).
     *
     * @param ex body validation failure
     * @return 400 with field-level messages
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodArgumentNotValid(
            final MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .findFirst()
                .orElse("Validation failed");
        log.error("Body validation failed: {}", message);
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Validation failed: " + message));
    }

    /**
     * 🔧 Deviation: legacy returned 500 here (no handler → catch-all won).
     *
     * @param ex unreadable/malformed request body
     * @return 400 with a stable message
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleNotReadable(final HttpMessageNotReadableException ex) {
        log.error("Malformed request body: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Validation failed: malformed request body"));
    }

    @ExceptionHandler(HttpClientErrorException.class)
    public ResponseEntity<ApiResponse<Object>> handleHttpClientError(final HttpClientErrorException ex) {
        log.error("Upstream client error: {}", ex.getMessage());
        return ResponseEntity
                .status(ex.getStatusCode())
                .body(ApiResponse.error("API call failed: " + ex.getMessage()));
    }

    @ExceptionHandler(HttpServerErrorException.class)
    public ResponseEntity<ApiResponse<Object>> handleHttpServerError(final HttpServerErrorException ex) {
        log.error("Upstream server error: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Server error: " + ex.getMessage()));
    }

    /**
     * Catch-all. 🔧 Deviation: no exception message in the response body
     * (legacy leaked internals); full detail is logged.
     *
     * @param ex unexpected failure
     * @return 500 with a generic message
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleAll(final Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("An unexpected error occurred"));
    }
}
