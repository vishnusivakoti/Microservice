package com.billavenue.bbps.dto;

import java.util.List;

import lombok.Data;

/**
 * Prepaid Recharge Validation response (doc 4.6 JSON sample / 4.8 element
 * table) — 1:1 port of legacy {@code PrepaidRechargeValidationResponse}
 * (declaration order = JSON key order).
 */
@Data
public class PrepaidRechargeValidationResponse {

    private String responseCode;
    private String responseReason;
    private String refId;
    private String txnRefId;
    private String inputParam;
    private String agentId;
    private String rechargeAmount;
    private ErrorInfo errorInfo;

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
