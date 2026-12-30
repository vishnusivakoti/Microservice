package com.billavenue.bbps.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.billavenue.bbps.dto.Ccf1PreviewRequest;
import com.billavenue.bbps.dto.Ccf1PreviewResponse;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.exception.BillAvenueException;

/**
 * CCF1 fee preview — additive route (audit §8, user-approved 2026-12-29):
 * the retailer sees the convenience fee <b>before</b> collecting cash, and
 * the quote is re-verified implicitly at payment time because both paths
 * share the same metadata resolution, category resolver and fee sourcing.
 *
 * <p>Category resolution and fee sourcing are byte-for-byte the payment
 * path's logic: {@link BillerInfoService#resolveAndPersist} (cache first,
 * MDM refresh on a miss — remediation guide §2/P0), {@link
 * CCF1CalculationService#resolveMandatoryCategory} (MDM category first,
 * ID-prefix fallback) and {@link CCF1CalculationService#quote} (MDM
 * {@code <interchangeFeeCCF1>} block only — since 2026-12-30 a missing fee
 * block is a 400 configuration error, never an example fee, per remediation
 * guide §4).</p>
 */
@Service
public class Ccf1PreviewService {

    private static final Logger log = LoggerFactory.getLogger(Ccf1PreviewService.class);

    private final BillerInfoService billerInfoService;
    private final CCF1CalculationService ccf1CalculationService;

    /**
     * @param billerInfoService    cached MDM biller rows + refresh path
     * @param ccf1CalculationService fee math + category resolver
     */
    public Ccf1PreviewService(final BillerInfoService billerInfoService,
                              final CCF1CalculationService ccf1CalculationService) {
        this.billerInfoService = billerInfoService;
        this.ccf1CalculationService = ccf1CalculationService;
    }

    /**
     * Quote the CCF1 fee for a biller + amount.
     *
     * @param request billerId (required) + amount in paise (required, &gt; 0)
     * @return the fee quote — {@code ccf1Mandatory=false} and null fee fields
     *         for billers outside the three mandatory categories
     * @throws BillAvenueException HTTP 400 on missing/invalid input
     */
    public Ccf1PreviewResponse preview(final Ccf1PreviewRequest request) {
        if (request == null || request.getBillerId() == null
                || request.getBillerId().isBlank()) {
            throw new BillAvenueException("billerId is required");
        }
        if (request.getAmount() == null || request.getAmount() <= 0) {
            throw new BillAvenueException(
                    "amount must be a positive number (paise)");
        }

        final String billerId = request.getBillerId().trim();
        final long amount = request.getAmount();
        // same resolution as the payment path: cache first, MDM refresh on a
        // miss (remediation guide §2/P0) — the quote must see the same
        // master data the payment will be judged on
        final Optional<BillerInfo> resolved = billerInfoService.resolveAndPersist(billerId);
        final Optional<BillerInfo> info = resolved != null ? resolved : Optional.empty();
        final String mdmCategory = info.isPresent()
                ? info.get().getBillerCategory() : null;
        final String category = ccf1CalculationService
                .resolveMandatoryCategory(mdmCategory, billerId);

        final Ccf1PreviewResponse response = new Ccf1PreviewResponse();
        response.setBillerId(billerId);
        response.setBillerCategory(mdmCategory);
        response.setAmount(amount);

        if (category == null) {
            // not one of the three mandatory categories → tag optional,
            // makePayment never auto-calculates → nothing to quote
            response.setCcf1Mandatory(false);
            response.setTotalAmount(amount);
            log.info("CCF1 preview: biller {} not CCF1-mandatory "
                    + "(mdmCategory: {})", billerId, mdmCategory);
            return response;
        }

        final String mdmRawXml = info.isPresent() ? info.get().getRawResponse() : null;
        // throws (400) when the biller has no usable fee block — quoting a
        // generic fee the CU would reject is worse than quoting nothing
        final CCF1CalculationService.FeeQuote quote =
                ccf1CalculationService.quote(amount, mdmRawXml, billerId);

        response.setCcf1Mandatory(true);
        response.setBillerCategory(category);
        response.setFlatFee(quote.flatFee());
        response.setPercentFee(quote.percentFee());
        response.setFeeSource(quote.fromMdm() ? "MDM" : "DEFAULT");
        response.setCcf1(quote.ccf1());
        response.setTotalAmount(amount + Long.parseLong(quote.ccf1()));
        log.info("CCF1 preview: biller {} amount {} → ccf1 {} (source: {})",
                billerId, amount, quote.ccf1(),
                quote.fromMdm() ? "MDM" : "DEFAULT");
        return response;
    }
}
