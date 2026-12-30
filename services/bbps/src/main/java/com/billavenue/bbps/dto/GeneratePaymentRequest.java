package com.billavenue.bbps.dto;

import java.util.List;

import lombok.Data;

/**
 * {@code /generate-payment-request} body — 1:1 port of the legacy DTO
 * (plain JSON, field names and declaration order are the contract; captured
 * live from the frontend flow 2026-12-27: {@code {billFetchRequest,
 * billFetchResponse, paymentMode}} — PayBills.tsx:299).
 */
@Data
public class GeneratePaymentRequest {
    private BillFetchRequest billFetchRequest;
    private BillFetchResponse billFetchResponse;
    private String paymentMode;
    private String selectedAmountOption;

    /**
     * User-entered payment amount (fix 2, user decision 2026-12-27): used
     * when {@code billerPaymentExactness = "Exact and above"} — the value the
     * agent typed instead of the fetched bill amount. Same units as
     * {@code billAmount} (whole paise, numeric). When present and non-blank
     * it <b>always wins</b> over the fetched/selected amount (same rule as
     * client-provided CCF1). For "Exact" billers the field is simply not
     * sent and the fetched amount is taken directly.
     */
    private String paidAmount;

    @Data
    public static class BillFetchRequest {
        private String agentId;
        private AgentDeviceInfo agentDeviceInfo;
        private CustomerInfo customerInfo;
        private String billerId;
        private InputParams inputParams;
    }

    @Data
    public static class AgentDeviceInfo {
        private String ip;
        private String initChannel;
        private String mac;
    }

    @Data
    public static class CustomerInfo {
        private String customerMobile;
        // Explicit wire name: Jackson's derived property would be
        // "remitter_name", rejecting the name the doc/legacy payment XML
        // uses — legacy's BillPaymentRequest.CustomerInfo carries the same
        // annotation; the alias keeps the legacy-derived name accepted too.
        @com.fasterxml.jackson.annotation.JsonProperty("REMITTER_NAME")
        @com.fasterxml.jackson.annotation.JsonAlias("remitter_name")
        private String REMITTER_NAME;
        private String customerEmail;
        private String customerAdhaar;
        private String customerPan;
    }

    @Data
    public static class BillFetchResponse {
        private String responseCode;
        private String billerId;
        private String requestId;
        private InputParams inputParams;
        private BillerResponse billerResponse;
        private AdditionalInfo additionalInfo;
        private ErrorInfo errorInfo;
    }

    @Data
    public static class ErrorInfo {
        private List<Error> error;
    }

    @Data
    public static class Error {
        private String errorCode;
        private String errorMessage;
    }

    @Data
    public static class InputParams {
        private List<InputParam> input;
    }

    @Data
    public static class InputParam {
        private String paramName;
        private String paramValue;
    }

    @Data
    public static class BillerResponse {
        private String billAmount;
        private String billNumber;
        private String customerName;
        private String billDate;
        private String dueDate;
        private String billPeriod;
        private AmountOptions amountOptions;
    }

    @Data
    public static class AmountOptions {
        private List<Option> option;
    }

    @Data
    public static class Option {
        private String amountName;
        private String amountValue;
    }

    @Data
    public static class AdditionalInfo {
        private List<Info> info;
    }

    @Data
    public static class Info {
        private String infoName;
        private String infoValue;
    }
}
