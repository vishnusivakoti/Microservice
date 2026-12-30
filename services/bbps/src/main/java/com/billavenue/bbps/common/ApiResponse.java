package com.billavenue.bbps.common;

/**
 * Standard API response envelope — field names and factory semantics are
 * byte-compatible with the legacy {@code com.OneIndiaPay.dto.ApiResponse}:
 * all four keys are always serialized (including {@code "error": null}).
 *
 * @param <T> payload type
 */
public class ApiResponse<T> {

    private boolean success;
    private String message;
    private T data;
    private String error;

    /** No-args constructor for Jackson. */
    public ApiResponse() {
    }

    /**
     * Full constructor.
     *
     * @param success success flag
     * @param message human readable message
     * @param data    payload
     * @param error   error text (null on success)
     */
    public ApiResponse(final boolean success, final String message, final T data, final String error) {
        this.success = success;
        this.message = message;
        this.data = data;
        this.error = error;
    }

    /**
     * Success envelope with the default message {@code "Success"}.
     *
     * @param data payload
     * @param <T>  payload type
     * @return the envelope
     */
    public static <T> ApiResponse<T> success(final T data) {
        return new ApiResponse<>(true, "Success", data, null);
    }

    /**
     * Success envelope with a custom message.
     *
     * @param message human readable message
     * @param data    payload
     * @param <T>     payload type
     * @return the envelope
     */
    public static <T> ApiResponse<T> success(final String message, final T data) {
        return new ApiResponse<>(true, message, data, null);
    }

    /**
     * Error envelope where message and error carry the same text
     * (legacy behavior — both fields are set).
     *
     * @param message error text
     * @param <T>     payload type
     * @return the envelope
     */
    public static <T> ApiResponse<T> error(final String message) {
        return new ApiResponse<>(false, message, null, message);
    }

    /**
     * Error envelope with distinct message and error texts.
     *
     * @param message human readable message
     * @param error   error text
     * @param <T>     payload type
     * @return the envelope
     */
    public static <T> ApiResponse<T> error(final String message, final String error) {
        return new ApiResponse<>(false, message, null, error);
    }

    /**
     * @return the success flag
     */
    public boolean isSuccess() {
        return success;
    }

    /**
     * @param success the success flag to set
     */
    public void setSuccess(final boolean success) {
        this.success = success;
    }

    /**
     * @return the message
     */
    public String getMessage() {
        return message;
    }

    /**
     * @param message the message to set
     */
    public void setMessage(final String message) {
        this.message = message;
    }

    /**
     * @return the payload
     */
    public T getData() {
        return data;
    }

    /**
     * @param data the payload to set
     */
    public void setData(final T data) {
        this.data = data;
    }

    /**
     * @return the error text
     */
    public String getError() {
        return error;
    }

    /**
     * @param error the error text to set
     */
    public void setError(final String error) {
        this.error = error;
    }
}
