package com.billavenue.bbps.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.billavenue.bbps.exception.BillAvenueException;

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
 *       (3581–3582); feeMinAmt/feeMaxAmt are reference-only (3592–3593).
 *       <b>Since 2026-12-30 the payment path no longer falls back to them</b>
 *       (remediation guide §4/P0): a mandatory CCF1 with no usable biller
 *       fee block is blocked with a configuration error instead.</li>
 * </ul>
 *
 * <p>{@code calculateCCF1WithGST} keeps the legacy {@code "0"}-on-failure
 * contract for malformed <b>input values</b>; an unresolvable fee
 * <b>configuration</b> now fails the payment loudly — see
 * {@link #calculateCCF1(String, long, String, String)}.</p>
 */
@Service
public class CCF1CalculationService {

    private static final Logger log = LoggerFactory.getLogger(CCF1CalculationService.class);

    /**
     * GST 18% (doc 3615–3619) kept as an <b>exact decimal</b> — the fee maths
     * is BigDecimal end-to-end since the remediation guide §9/P0 of 2026-12-30
     * (binary {@code double} rounds {@code 10000 × 1.2%} down to
     * {@code 119.99999999999998}, and a single {@code Math.floor} then returns
     * one paise less than the true fee, which the CU rejects with E086).
     */
    private static final BigDecimal GST_RATE = new BigDecimal("18");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /**
     * Doc example values (3581–3582) and the legacy hardcode ("can be fetched
     * from biller MDM"). Wrong defaults cannot settle: the CU rejects a
     * mismatched fee with {@code E086} (live-proven 2026-12-28/29 — PREP sent
     * 330 instead of 590, STAT sent 259 instead of 118).
     *
     * <p>Since 2026-12-30 they are reachable <b>only</b> through the legacy
     * {@link #calculateCCF1(String, long)} formula reference — the payment and
     * preview paths fail loudly instead of substituting them (remediation
     * guide §4/P0).</p>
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
     * @param fromMdm     always {@code true} since 2026-12-30 — a quote with
     *                    anything other than the biller's own fees is refused
     */
    public record FeeQuote(long amount, String flatFee, String percentFee,
                           String ccf1, boolean fromMdm) {
    }

    /**
     * Calculate CCF1 fee with GST as per NBBL guidelines.
     * Formula: CCF1 = (Payment Amount * percentFee / 100) + flatFee;
     * CCF1 + GST = CCF1 + (CCF1 * 18 / 100), floored.
     *
     * <p><b>Decimal arithmetic, floor once</b> (remediation guide §9/P0,
     * 2026-12-30): every step is {@link BigDecimal} and the only rounding in
     * the whole calculation is the final {@code FLOOR} the doc asks for
     * (3623–3624). The previous {@code double} version could land a paise
     * <i>below</i> the exact answer — {@code 10000 × 1.2%} is
     * {@code 119.99999999999998} in binary floating point, so flat fee 80
     * produced {@code 235.99999999999997 → 235} where the exact fee is
     * {@code 236} — and the CU rejects a one-paise-wrong fee with
     * {@code E086}. Decimal {@code flatFee}/{@code percentFee} strings (MDM
     * sends {@code "500.00"}) are now accepted instead of failing to
     * {@code "0"}.</p>
     *
     * @param paymentAmount amount in paise
     * @param flatFee       flat fee in paise (integer or decimal string)
     * @param percentFee    percentage fee (e.g. {@code "1.2"})
     * @return CCF1 fee with GST floored to an integer, as a string
     *         ({@code "0"} on any failure — legacy behavior)
     */
    public String calculateCCF1WithGST(final String paymentAmount,
                                       final String flatFee,
                                       final String percentFee) {
        try {
            final BigDecimal amount = new BigDecimal(paymentAmount);
            final BigDecimal flat = new BigDecimal(flatFee);
            final BigDecimal percent = new BigDecimal(percentFee);

            // CCF1 = (amount × percent / 100) + flat — exact, no rounding
            final BigDecimal ccf1 = amount.multiply(percent).divide(HUNDRED).add(flat);

            // + 18% GST — still exact, no rounding
            final BigDecimal ccf1WithGST = ccf1.add(ccf1.multiply(GST_RATE).divide(HUNDRED));

            // the ONE rounding of the calculation: floor (doc 3623–3624)
            final long finalCCF1 = ccf1WithGST.setScale(0, RoundingMode.FLOOR).longValueExact();

            log.info("CCF1 Calculation: Amount={}, FlatFee={}, PercentFee={}%, CCF1={}, CCF1+GST={}",
                    amount.stripTrailingZeros().toPlainString(),
                    flat.stripTrailingZeros().toPlainString(),
                    percent.stripTrailingZeros().toPlainString(),
                    ccf1.stripTrailingZeros().toPlainString(), finalCCF1);

            return String.valueOf(finalCCF1);

        } catch (Exception e) {
            log.error("Error calculating CCF1", e);
            return "0";
        }
    }

    /**
     * Doc worked-example formula with the doc's own example constants —
     * {@code 10000 / flat 100 / 1.2% → 220 → 259.6 → 259} (3608–3624),
     * pinned by {@code docExample_10000_paisa_flat100_percent1_2_is259}.
     *
     * <p><b>Not used by the payment path any more</b> (remediation guide §4/P0
     * of 2026-12-30): a biller must be priced from its own
     * {@code <interchangeFeeCCF1>} block, never from example constants — this
     * signature survives as the formula reference and for legacy call-site
     * parity.</p>
     *
     * @param billerCategory one of the three CCF1 categories (unused, call-site clarity)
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
     * Quote the fee the payment would carry — the biller's own MDM fees, the
     * same sourcing {@link #calculateCCF1(String, long, String, String)} uses,
     * exposed for the {@code /ccf1-preview} endpoint (retailer sees the fee
     * before collecting cash — audit §8, user-approved 2026-12-29).
     *
     * <p>Since 2026-12-30 there is <b>no default-fee quote</b> either
     * (remediation guide §4/§5): quoting an example fee the CU would reject
     * is worse than telling the retailer the fee is unavailable, so a missing
     * or unparseable {@code <interchangeFeeCCF1>} block throws the same
     * configuration error the payment path throws.</p>
     *
     * @param amount    payment amount in paise
     * @param mdmRawXml {@code biller_info.raw_response} or {@code null}
     * @return the fee quote (CCF1 includes GST, floored, always {@code fromMdm})
     * @throws BillAvenueException HTTP 400 when the fee block is unusable
     */
    public FeeQuote quote(final long amount, final String mdmRawXml) {
        return quote(amount, mdmRawXml, null);
    }

    /**
     * Same as {@link #quote(long, String)} but names the biller in the
     * failure message.
     *
     * @param billerId the quoted biller (nullable, for the error message)
     * @return the fee quote
     * @throws BillAvenueException HTTP 400 when the fee block is unusable
     */
    public FeeQuote quote(final long amount, final String mdmRawXml,
                          final String billerId) {
        final double[] fees = parseMdmCcf1Fees(mdmRawXml);
        if (fees == null) {
            log.error("No usable <interchangeFeeCCF1> block in the MDM response "
                    + "for biller {} — CCF1 quote unavailable", billerId);
            throw new BillAvenueException("CCF1 configuration unavailable: the "
                    + "biller master data carries no usable <interchangeFeeCCF1> "
                    + "fee block"
                    + (billerId != null ? " (billerId: " + billerId + ")" : "")
                    + " — fee cannot be quoted until it is available");
        }
        final String flat = String.valueOf((long) fees[0]);
        final String percent = String.valueOf(fees[1]);
        return new FeeQuote(amount, flat, percent,
                calculateCCF1WithGST(String.valueOf(amount), flat, percent), true);
    }

    /**
     * Calculate CCF1 using the biller's <b>own</b> MDM fee configuration —
     * doc 3570–3573: "Billers will not charge a uniform CCF1 fee", so the
     * per-biller fees (3575–3585) are the only source that can be right.
     * Live UAT proof 2026-12-28: {@code PREP00000NAT8K} MDM = flatFee 500 /
     * percentFee 0.00 → 590 with GST; the default 330 was rejected with
     * {@code E086 CCF1 mismatch} — and on 2026-12-30 {@code STAT00001NATUM}
     * was rejected the same way because an uncached biller fell back to the
     * shared 100 / 1.2 defaults and sent 259 instead of the doc's 118
     * ({@code Ccf1!D6}).
     *
     * <p><b>No generic fallback any more</b> (remediation guide §4/P0): when
     * the stored MDM response has no usable {@code <interchangeFeeCCF1>}
     * block the payment is stopped with a configuration error instead of
     * being priced with example constants — an unresolvable mandatory fee
     * must never be silently substituted, and the CU would reject the wrong
     * value with {@code E086} anyway. The caller refreshes the MDM first
     * ({@code BillerInfoService.resolveAndPersist}), so this only fires when
     * master data genuinely lacks the fee block.</p>
     *
     * @param billerCategory one of the three CCF1 categories (call-site clarity)
     * @param amount         payment amount in paise
     * @param mdmRawXml      {@code biller_info.raw_response} (MDM billerInfoResponse
     *                       XML) or {@code null} when the biller is not cached
     * @return CCF1 + GST in paise (floored)
     * @throws BillAvenueException HTTP 400 when no usable fee block exists
     */
    public long calculateCCF1(final String billerCategory, final long amount,
                              final String mdmRawXml) {
        return calculateCCF1(billerCategory, amount, mdmRawXml, null);
    }

    /**
     * Same as {@link #calculateCCF1(String, long, String)} but names the
     * biller in the failure message — the guide requires the missing biller
     * id to be logged when the fee cannot be resolved.
     *
     * @param billerId the paying biller (nullable, for the error message)
     * @return CCF1 + GST in paise (floored)
     * @throws BillAvenueException HTTP 400 when no usable fee block exists
     */
    public long calculateCCF1(final String billerCategory, final long amount,
                              final String mdmRawXml, final String billerId) {
        final double[] fees = parseMdmCcf1Fees(mdmRawXml);
        if (fees == null) {
            log.error("No usable <interchangeFeeCCF1> block in the MDM response "
                            + "for biller {} (category {}) — mandatory CCF1 "
                            + "cannot be calculated, payment blocked",
                    billerId, billerCategory);
            throw new BillAvenueException("CCF1 configuration unavailable: the "
                    + "biller master data carries no usable <interchangeFeeCCF1> "
                    + "fee block for category \"" + billerCategory + "\""
                    + (billerId != null ? " (billerId: " + billerId + ")" : "")
                    + " — payment blocked until the fee is available");
        }
        // flatFee may arrive decimal ("500.00") — floor to the paise integer
        // the GST formula expects (Long.parseLong would throw → "0").
        final String ccf1 = calculateCCF1WithGST(String.valueOf(amount),
                String.valueOf((long) fees[0]), String.valueOf(fees[1]));
        log.info("CCF1 from biller MDM fees: flatFee={}, percentFee={}, billerId={}",
                fees[0], fees[1], billerId);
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
            log.debug("MDM CCF1 fee block unparseable — the fee will be "
                    + "refused instead of defaulted", e);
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
