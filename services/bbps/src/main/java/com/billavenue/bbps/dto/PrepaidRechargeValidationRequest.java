package com.billavenue.bbps.dto;

import lombok.Data;

/**
 * Prepaid Recharge Validation request (doc v2.4.1 4.5 JSON sample / 4.7
 * element table) — 1:1 port of legacy {@code PrepaidRechargeValidationRequest}:
 * flat fields, {@code rechargeAmount} and {@code inputParam} as Strings
 * (legacy sends them quoted; the doc sample shows bare numbers — pinned as a
 * doc-gap test). {@code rechargeAmount} is in RUPEES per doc 4.7 (unlike
 * every other amount in the platform, which is paise).
 */
@Data
public class PrepaidRechargeValidationRequest {
    private String agentId;
    private String billerId;
    private String rechargeAmount;
    private String inputParam;
    private String isSpecial;
}
