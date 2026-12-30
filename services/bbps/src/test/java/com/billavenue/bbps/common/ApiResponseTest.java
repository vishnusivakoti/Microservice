package com.billavenue.bbps.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Envelope factory semantics — byte-compat pins (DESIGN-LOCK §3.3): all four
 * keys always serialized, {@code error} null on success, error factories set
 * <b>both</b> {@code message} and {@code error} to the same text (legacy
 * behavior).
 */
class ApiResponseTest {

    @Test
    void success_withData_setsDefaults() {
        ApiResponse<String> r = ApiResponse.success("payload");

        assertThat(r.isSuccess()).isTrue();
        assertThat(r.getMessage()).isEqualTo("Success");
        assertThat(r.getData()).isEqualTo("payload");
        assertThat(r.getError()).isNull();
    }

    @Test
    void success_withMessageAndData_keepsErrorNull() {
        ApiResponse<Integer> r = ApiResponse.success("User fetched successfully", 42);

        assertThat(r.isSuccess()).isTrue();
        assertThat(r.getMessage()).isEqualTo("User fetched successfully");
        assertThat(r.getData()).isEqualTo(42);
        assertThat(r.getError()).isNull();
    }

    @Test
    void error_setsMessageAndErrorToSameText() {
        ApiResponse<Object> r = ApiResponse.error("Email already registered");

        assertThat(r.isSuccess()).isFalse();
        assertThat(r.getMessage()).isEqualTo("Email already registered");
        assertThat(r.getError()).isEqualTo("Email already registered");
        assertThat(r.getData()).isNull();
    }

    @Test
    void error_withDistinctTexts_keepsBoth() {
        ApiResponse<Object> r = ApiResponse.error("msg", "err");

        assertThat(r.isSuccess()).isFalse();
        assertThat(r.getMessage()).isEqualTo("msg");
        assertThat(r.getError()).isEqualTo("err");
        assertThat(r.getData()).isNull();
    }

    @Test
    void settersAndGetters_roundTrip() {
        ApiResponse<String> r = new ApiResponse<>();
        r.setSuccess(true);
        r.setMessage("m");
        r.setData("d");
        r.setError(null);

        assertThat(r.isSuccess()).isTrue();
        assertThat(r.getMessage()).isEqualTo("m");
        assertThat(r.getData()).isEqualTo("d");
        assertThat(r.getError()).isNull();
    }

    @Test
    void fullConstructor_setsAllFields() {
        ApiResponse<String> r = new ApiResponse<>(false, "m", "d", "e");

        assertThat(r.isSuccess()).isFalse();
        assertThat(r.getMessage()).isEqualTo("m");
        assertThat(r.getData()).isEqualTo("d");
        assertThat(r.getError()).isEqualTo("e");
    }
}
