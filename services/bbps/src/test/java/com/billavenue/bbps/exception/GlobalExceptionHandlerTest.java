package com.billavenue.bbps.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import com.billavenue.bbps.common.ApiResponse;

import jakarta.validation.ConstraintViolationException;

/**
 * {@link GlobalExceptionHandler} mappings — legacy-identical statuses plus the
 * two approved 🔧 deviations (body validation → 400, catch-all message
 * redaction).
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    /** Anchor method for building a {@link MethodParameter} in tests. */
    @SuppressWarnings("unused")
    public void methodParameterAnchor() {
    }

    private static void assertErrorEnvelope(final ResponseEntity<ApiResponse<Object>> resp,
                                            final HttpStatus status,
                                            final String message) {
        assertThat(resp.getStatusCode()).isEqualTo(status);
        ApiResponse<Object> body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.isSuccess()).isFalse();
        assertThat(body.getMessage()).isEqualTo(message);
        assertThat(body.getError()).isEqualTo(message);
        assertThat(body.getData()).isNull();
    }

    @Test
    void billAvenueException_mapsTo400_withMessage() {
        assertErrorEnvelope(
                handler.handleBillAvenueException(new BillAvenueException("Email already registered")),
                HttpStatus.BAD_REQUEST, "Email already registered");
    }

    @Test
    void constraintViolation_mapsTo400_withPrefixedMessage() {
        assertErrorEnvelope(
                handler.handleConstraintViolation(
                        new ConstraintViolationException("Biller ID must be exactly 14 characters", null)),
                HttpStatus.BAD_REQUEST,
                "Validation failed: Biller ID must be exactly 14 characters");
    }

    @Test
    void methodArgumentNotValid_mapsTo400_firstFieldError() throws Exception {
        var bindingResult = new BeanPropertyBindingResult(new Object(), "target");
        bindingResult.addError(new FieldError("target", "email", "Invalid email format"));
        MethodParameter parameter = new MethodParameter(
                GlobalExceptionHandlerTest.class.getMethod("methodParameterAnchor"), -1);
        var ex = new MethodArgumentNotValidException(parameter, bindingResult);

        assertErrorEnvelope(handler.handleMethodArgumentNotValid(ex),
                HttpStatus.BAD_REQUEST, "Validation failed: email: Invalid email format");
    }

    @Test
    void malformedBody_mapsTo400_stableMessage() {
        assertErrorEnvelope(
                handler.handleNotReadable(new HttpMessageNotReadableException("boom", null, null)),
                HttpStatus.BAD_REQUEST, "Validation failed: malformed request body");
    }

    @Test
    void httpClientError_passesUpstreamStatusThrough() {
        var ex = new HttpClientErrorException(HttpStatus.NOT_FOUND, "404 Not Found");

        ResponseEntity<ApiResponse<Object>> resp = handler.handleHttpClientError(ex);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).isNotNull();
        // getMessage() = "<status> <reason>" — identical concat as legacy
        assertThat(resp.getBody().getMessage()).isEqualTo("API call failed: 404 404 Not Found");
    }

    @Test
    void httpServerError_mapsTo500() {
        var ex = new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR);

        ResponseEntity<ApiResponse<Object>> resp = handler.handleHttpServerError(ex);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().getMessage()).startsWith("Server error: ");
    }

    @Test
    void catchAll_mapsTo500_andDoesNotLeakExceptionMessage() {
        var ex = new IllegalStateException("secret internal detail 12345");

        ResponseEntity<ApiResponse<Object>> resp = handler.handleAll(ex);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertErrorEnvelope(resp, HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
        // 🔧 deviation from legacy: no internals echoed to the caller.
        assertThat(resp.getBody().getMessage()).doesNotContain("secret internal detail");
    }
}
