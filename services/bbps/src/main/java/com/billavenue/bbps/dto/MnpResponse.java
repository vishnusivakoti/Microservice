package com.billavenue.bbps.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

/**
 * Prepaid MNP check response — 1:1 port of legacy {@code MnpResponse}
 * (declaration order = JSON key order; capitalized keys pinned by
 * {@code @JsonProperty} exactly as legacy, doc 2.6 sample shape plus the
 * legacy {@code responseCode}/{@code responseReason}/{@code errorInfo}
 * envelope fields).
 */
@Data
public class MnpResponse {

    private String responseCode;
    private String responseReason;
    private ErrorInfo errorInfo;

    @JsonProperty("MobileNo")
    private String MobileNo;

    @JsonProperty("SystemReferenceNo")
    private String SystemReferenceNo;

    @JsonProperty("CorpRefNo")
    private String CorpRefNo;

    @JsonProperty("CurrentOperator")
    private String CurrentOperator;

    @JsonProperty("CurrentLocation")
    private String CurrentLocation;

    @JsonProperty("PreviousOperator")
    private String PreviousOperator;

    @JsonProperty("PreviousLocation")
    private String PreviousLocation;

    @JsonProperty("Ported")
    private Boolean Ported;

    @JsonProperty("Charged")
    private String Charged;

    @JsonProperty("Error")
    private String Error;

    @Data
    public static class ErrorInfo {
        private List<ErrorDetail> error;
    }

    @Data
    public static class ErrorDetail {
        private String errorCode;
        private String errorMessage;
    }
}
