package com.billavenue.bbps.dto;

import lombok.Data;

/**
 * {@code POST /api/v1/billavenue/ccf1-preview} response — the exact fee
 * {@code makePayment} would attach, quoted <b>before</b> cash collection
 * (audit §8, user-approved 2026-12-29).
 *
 * <p>Fee sourcing mirrors the payment path: the biller's own MDM
 * {@code <interchangeFeeCCF1>} block when the cached response has one
 * (doc 3570–3585), the shared defaults (doc MDM example 3581–3582)
 * otherwise — {@code feeSource} is {@code "MDM"} or {@code "DEFAULT"}.</p>
 *
 * <p>For billers outside the three mandatory categories (doc 3566–3568)
 * {@code ccf1Mandatory} is false and the fee fields are {@code null} —
 * the tag is optional there and no auto-calculation happens at payment
 * time.</p>
 */
@Data
public class Ccf1PreviewResponse {

    /** Echo of the requested biller id. */
    private String billerId;

    /** Resolved category: the canonical mandatory category when applicable,
     *  else the cached MDM {@code biller_category} (null when uncached). */
    private String billerCategory;

    /** True for NCMC Recharge / Prepaid Meter / National Pension System. */
    private boolean ccf1Mandatory;

    /** Payment amount in paise (echo). */
    private long amount;

    /** Flat fee in paise the calculation uses (null when not mandatory). */
    private String flatFee;

    /** Percentage fee the calculation uses (null when not mandatory). */
    private String percentFee;

    /** {@code "MDM"} or {@code "DEFAULT"} (null when not mandatory). */
    private String feeSource;

    /** CCF1 <b>including</b> 18% GST, floored, in paise (null when not mandatory). */
    private String ccf1;

    /** amount + ccf1 in paise — what the retailer should collect (null when not mandatory). */
    private Long totalAmount;
}
