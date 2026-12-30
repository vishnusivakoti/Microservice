package com.billavenue.bbps.dto;

import java.util.List;

import lombok.Data;

/**
 * Input of the legacy {@code POST /prepaid/payment-request} route —
 * 1:1 port of legacy {@code PrepaidPaymentRequest} plus ONE additive,
 * optional field: {@code inputParams} (superset — a body without it is
 * byte-identical to legacy). Legacy's fixed field set can only express
 * Mobile Number/Circle/Location/Id, which cannot carry DTH-style params
 * (e.g. {@code CustomerId}) — the CU answers {@code E135} without them.
 * {@code amount} is a String parsed with {@code Long.parseLong} in the
 * builder (legacy quirk: a non-numeric value throws before any response
 * is built).
 */
@Data
public class PrepaidPaymentRequest {
    private String billerId;
    private String mobileNumber;
    private String location;
    private String circle;
    private String amount;
    private String customerMobile;
    private String planId;
    private InputParams inputParams;

    /** Mirrors {@link BillPaymentRequest.InputParams} JSON shape. */
    @Data
    public static class InputParams {

        private List<Input> input;
    }

    /** One wire input pair ({@code paramName}/{@code paramValue}). */
    @Data
    public static class Input {

        private String paramName;
        private String paramValue;
    }
}
