package com.billavenue.bbps.dto;

import java.util.List;

import lombok.Data;

/**
 * One row of {@code GET /api/v1/billavenue/biller-info/full} — the additive
 * sibling of {@link BillerSummary} that additionally exposes the four MDM
 * behavior flags the frontend needs to drive its UI (user decisions
 * 2026-12-27):
 *
 * <ul>
 *   <li>{@code billerAdhoc} — may the agent pay a flexible amount (doc 693–698);</li>
 *   <li>{@code billerPaymentExactness} — Exact / Exact and above / Exact and
 *       below (doc 701–704): drives whether the frontend asks the user for an
 *       amount ({@code paidAmount});</li>
 *   <li>{@code billerFetchRequiremet} — MANDATORY / OPTIONAL / NOT_SUPPORTED
 *       (doc 700): drives fetch-vs-direct-payment (replaces the frontend's
 *       category-name heuristic);</li>
 *   <li>{@code billerSupportBillValidation} — MANDATORY / OPTIONAL /
 *       NOT_SUPPORTED (doc 706–710): drives the validation entry point.</li>
 * </ul>
 *
 * <p>Field names keep the <b>MDM/wire spellings</b> (including the legacy
 * typo {@code billerFetchRequiremet}) so the frontend reads the same keys it
 * already parses from {@code GET /biller-info/{billerId}}. JSON key order =
 * declaration order. {@code GET /biller-info/all} is untouched (byte-pinned
 * vs legacy).</p>
 */
@Data
public class BillerDetail {
    private String billerId;
    private String billerName;
    private String billerCategory;
    private String billerAdhoc;
    private String billerPaymentExactness;
    private String billerFetchRequiremet;
    private String billerSupportBillValidation;
    private List<BillerSummary.InputParam> inputParams;
}
