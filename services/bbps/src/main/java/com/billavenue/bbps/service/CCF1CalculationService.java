package com.billavenue.bbps.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * CCF1 (Customer Convenience Fee) calculation per NBBL guidelines —
 * 1:1 port of the legacy {@code CCF1CalculationService} (read the legacy
 * source in full before changing anything here).
 *
 * <p>Doc BBPS v2.8.5 3563–3726:</p>
 *
 * <ul>
 *   <li>Categories: NCMC Recharge, Prepaid Meter, National Pension System
 *       (doc 3566–3568) — the tag is <b>mandatory</b> for them (3572–3573);</li>
 *   <li>Formula (3605–3606): {@code CCF1 = (amount * percentFee / 100) + flatFee};</li>
 *   <li>GST 18% (3615–3619), result <b>floored</b> (3621–3624) — the doc's
 *       worked example {@code 10000/100/1.2 → 220 → 259.6 → 259} is pinned
 *       by {@code docExample_10000_paisa_flat100_percent1_2_is259};</li>
 *   <li>values are in <b>paise</b> (3603, 3610–3611) and the payment
 *       {@code amountInfo.CCF1} carries CCF1 + GST (3726–3727);</li>
 *   <li>MDM fee defaults: legacy hardcodes flatFee=100, percentFee=1.2
 *       ("can be fetched from biller MDM") — exactly the doc's MDM example
 *       (3581–3582); feeMinAmt/feeMaxAmt are reference-only (3592–3593).</li>
 * </ul>
 *
 * <p>Any parse/calculation failure returns {@code "0"} (legacy behavior —
 * the fee silently falls back to zero rather than failing the payment).</p>
 */
@Service
public class CCF1CalculationService {

    private static final Logger log = LoggerFactory.getLogger(CCF1CalculationService.class);

    private static final double GST_RATE = 18.0;

    /**
     * Default fees used when the cached MDM response carries no
     * {@code <interchangeFeeCCF1>} block — exactly the doc's MDM example
     * values (3581–3582) and the legacy hardcode ("can be fetched from
     * biller MDM"). Wrong defaults cannot settle: the CU rejects a
     * mismatched fee with {@code E086} (live-proven 2026-12-28/29).
     */
    private static final String DEFAULT_FLAT_FEE = "100";
    private static final String DEFAULT_PERCENT_FEE = "1.2";

    /** First {@code <interchangeFeeCCF1>} block of the MDM response (doc 3578). */
    private static final Pattern FEE_BLOCK_PATTERN =
            Pattern.compile("(?s)<interchangeFeeCCF1>(.*?)</interchangeFeeCCF1>");

    /**
     * A fee quotation for the preview endpoint: the exact fees that
     * {@link #calculateCCF1(String, long, String)} would use, plus whether
     * they came from the biller's MDM or the shared defaults.
     *
     * @param amount      payment amount in paise
     * @param flatFee     flat fee in paise (as text, MDM may be decimal)
     * @param percentFee  percentage fee (e.g. {@code "1.2"})
     * @param ccf1        CCF1 + GST in paise, floored
     * @param fromMdm     true when the fees came from the biller's MDM block
     */
    public record FeeQuote(long amount, String flatFee, String percentFee,
                           String ccf1, boolean fromMdm) {
    }

    /**
     * Calculate CCF1 fee with GST as per NBBL guidelines.
     * Formula: CCF1 = (Payment Amount * percentFee / 100) + flatFee;
     * CCF1 + GST = CCF1 + (CCF1 * 18 / 100), floored.
     *
     * @param paymentAmount amount in paise
     * @param flatFee       flat fee in paise
     * @param percentFee    percentage fee (e.g. {@code "1.2"})
     * @return CCF1 fee with GST floored to an integer, as a string
     *         ({@code "0"} on any failure — legacy behavior)
     */
    public String calculateCCF1WithGST(final String paymentAmount,
                                       final String flatFee,
                                       final String percentFee) {
        try {
            final long amount = Long.parseLong(paymentAmount);
            final long flat = Long.parseLong(flatFee);
            final double percent = Double.parseDouble(percentFee);

            // Calculate CCF1
            final double ccf1 = (amount * percent / 100) + flat;

            // Add GST
            final double ccf1WithGST = ccf1 + (ccf1 * GST_RATE / 100);

            // Floor to nearest integer (doc 3623–3624)
            final long finalCCF1 = (long) Math.floor(ccf1WithGST);

            log.info("CCF1 Calculation: Amount={}, FlatFee={}, PercentFee={}%, CCF1={}, CCF1+GST={}",
                    amount, flat, percent, (long) ccf1, finalCCF1);

            return String.valueOf(finalCCF1);

        } catch (Exception e) {
            log.error("Error calculating CCF1", e);
            return "0";
        }
    }

    /**
     * Calculate CCF1 for a biller category with the default fees
     * (legacy signature — the category is accepted for call-site clarity
     * but the fees are the shared defaults, exactly as in legacy).
     *
     * @param billerCategory one of the three CCF1 categories (unused, legacy parity)
     * @param amount         payment amount in paise
     * @return CCF1 + GST in paise (floored)
     */
    public long calculateCCF1(final String billerCategory, final long amount) {
        final String ccf1 = calculateCCF1WithGST(String.valueOf(amount),
                DEFAULT_FLAT_FEE, DEFAULT_PERCENT_FEE);
        return Long.parseLong(ccf1);
    }

    /**
     * Resolve which CCF1-<b>mandatory</b> category (if any) applies to a
     * biller — audit P1 fix, user-approved 2026-12-29. The doc defines
     * applicability by biller <b>category</b> (3566–3568), not by ID prefix,
     * so the cached MDM category ({@code biller_info.biller_category}) wins
     * whenever it is present; the legacy {@code STAT}/{@code PREP}/{@code NATI}
     * prefix heuristic remains the fallback for uncached billers or rows without a
     * category (the doc's own example {@code NATI00027NATIS} at 3644 shows
     * the prefix convention holds for NPS).
     *
     * @param mdmCategory {@code biller_info.biller_category} (nullable/blank
     *                    when the biller is uncached or MDM gave no category)
     * @param billerId    the payment's billerId (nullable)
     * @return the canonical category name ({@code "NCMC Recharge"},
     *         {@code "Prepaid Meter"} or {@code "National Pension System"}),
     *         or {@code null} when CCF1 must not be auto-calculated
     */
    public String resolveMandatoryCategory(final String mdmCategory, final String billerId) {
        if (mdmCategory != null && !mdmCategory.isBlank()) {
            final String trimmed = mdmCategory.trim();
            // MDM category present → authoritative, even when it contradicts
            // the ID prefix (a biller whose ID contains PREP but whose MDM
            // category is DTH is NOT a CCF1-mandatory biller).
            if (trimmed.equalsIgnoreCase("NCMC Recharge")) {
                return "NCMC Recharge";
            }
            if (trimmed.equalsIgnoreCase("Prepaid Meter")) {
                return "Prepaid Meter";
            }
            if (trimmed.equalsIgnoreCase("National Pension System")) {
                return "National Pension System";
            }
            return null;
        }
        if (billerId == null) {
            return null;
        }
        if (billerId.startsWith("STAT")) {
            return "NCMC Recharge";
        }
        if (billerId.contains("PREP")) {
            return "Prepaid Meter";
        }
        if (billerId.startsWith("NATI")) {
            return "National Pension System";
        }
        return null;
    }

    /**
     * Quote the fee the payment would carry: the biller's own MDM fees when
     * the cached response has an {@code <interchangeFeeCCF1>} block, the
     * shared defaults otherwise — same sourcing as
     * {@link #calculateCCF1(String, long, String)}, exposed with the inputs
     * for the {@code /ccf1-preview} endpoint (retailer sees the fee before
     * collecting cash — audit §8, user-approved 2026-12-29).
     *
     * @param amount    payment amount in paise
     * @param mdmRawXml {@code biller_info.raw_response} or {@code null}
     * @return the fee quote (CCF1 includes GST, floored)
     */
    public FeeQuote quote(final long amount, final String mdmRawXml) {
        final double[] fees = parseMdmCcf1Fees(mdmRawXml);
        if (fees != null) {
            final String flat = String.valueOf((long) fees[0]);
            final String percent = String.valueOf(fees[1]);
            return new FeeQuote(amount, flat, percent,
                    calculateCCF1WithGST(String.valueOf(amount), flat, percent), true);
        }
        return new FeeQuote(amount, DEFAULT_FLAT_FEE, DEFAULT_PERCENT_FEE,
                calculateCCF1WithGST(String.valueOf(amount),
                        DEFAULT_FLAT_FEE, DEFAULT_PERCENT_FEE),
                false);
    }

    /**
     * Calculate CCF1 using the biller's <b>own</b> MDM fee configuration when
     * the stored MDM response ({@code biller_info.raw_response}) carries an
     * {@code <interchangeFeeCCF1>} block — doc 3570–3573: "Billers will not
     * charge a uniform CCF1 fee", so the per-biller fees (3575–3585) win over
     * the shared defaults. Falls back to the default-fee path when the block
     * is absent or unparseable (legacy behavior preserved). Live UAT proof
     * 2026-12-28: {@code PREP00000NAT8K} MDM = flatFee 500 / percentFee 0.00
     * → 590 with GST; the default 330 was rejected with {@code E086 CCF1 mismatch}.
     *
     * @param billerCategory one of the three CCF1 categories (call-site clarity)
     * @param amount         payment amount in paise
     * @param mdmRawXml      {@code biller_info.raw_response} (MDM billerInfoResponse
     *                       XML) or {@code null} when the biller is not cached
     * @return CCF1 + GST in paise (floored)
     */
    public long calculateCCF1(final String billerCategory, final long amount,
                              final String mdmRawXml) {
        final double[] fees = parseMdmCcf1Fees(mdmRawXml);
        if (fees == null) {
            return calculateCCF1(billerCategory, amount);
        }
        // flatFee may arrive decimal ("500.00") — floor to the paise integer
        // the GST formula expects (Long.parseLong would throw → "0").
        final String ccf1 = calculateCCF1WithGST(String.valueOf(amount),
                String.valueOf((long) fees[0]), String.valueOf(fees[1]));
        log.info("CCF1 from biller MDM fees: flatFee={}, percentFee={}",
                fees[0], fees[1]);
        return Long.parseLong(ccf1);
    }

    /**
     * Extract {@code [flatFee, percentFee]} from the first
     * {@code <interchangeFeeCCF1>} block of the MDM response (doc 3578–3585);
     * {@code null} when the block or its tags are missing/unparseable
     * ({@code feeMinAmt}/{@code feeMaxAmt} are reference-only per 3592–3593).
     */
    private double[] parseMdmCcf1Fees(final String mdmRawXml) {
        if (mdmRawXml == null || mdmRawXml.isEmpty()) {
            return null;
        }
        try {
            final Matcher block = FEE_BLOCK_PATTERN.matcher(mdmRawXml);
            if (!block.find()) {
                return null;
            }
            final String feeXml = block.group(1);
            final String flatStr = feeTagValue(feeXml, "flatFee");
            final String percentStr = feeTagValue(feeXml, "percentFee");
            if (flatStr == null || percentStr == null) {
                return null;
            }
            return new double[] {
                    Double.parseDouble(flatStr), Double.parseDouble(percentStr) };
        } catch (final RuntimeException e) {
            log.debug("MDM CCF1 fee block unparseable — using default fees", e);
            return null;
        }
    }

    /** Trimmed inner text of {@code <tag>…</tag>} or {@code null}. */
    private String feeTagValue(final String feeXml, final String tag) {
        final Matcher m = Pattern
                .compile("<" + tag + ">\\s*([^<]*?)\\s*</" + tag + ">")
                .matcher(feeXml);
        return m.find() ? m.group(1).trim() : null;
    }

    /**
     * Check if a biller category requires CCF1 (doc 3566–3568).
     *
     * @param billerCategory category name
     * @return true for NCMC Recharge / Prepaid Meter / National Pension System
     */
    public boolean requiresCCF1(final String billerCategory) {
        if (billerCategory == null) {
            return false;
        }

        return billerCategory.equalsIgnoreCase("NCMC Recharge")
                || billerCategory.equalsIgnoreCase("Prepaid Meter")
                || billerCategory.equalsIgnoreCase("National Pension System");
    }
}
