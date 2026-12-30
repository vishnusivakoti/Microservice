package com.billavenue.bbps.dto;

import lombok.Data;

/**
 * {@code POST /api/v1/billavenue/ccf1-preview} request — additive route
 * (not in either BillAvenue PDF; user-approved 2026-12-29, audit §8: the
 * retailer must see the CCF1 fee <b>before</b> collecting cash).
 *
 * <p>Both fields are required — the service rejects missing/blank
 * {@code billerId} and missing/non-positive {@code amount} with
 * {@code BillAvenueException} → HTTP 400 (standard contract, no legacy
 * quirk applies to a new route).</p>
 */
@Data
public class Ccf1PreviewRequest {

    /** 14-char biller id, e.g. {@code PREP00000NAT8K}. */
    private String billerId;

    /** Payment amount in <b>paise</b> (same unit the payment API uses). */
    private Long amount;
}
