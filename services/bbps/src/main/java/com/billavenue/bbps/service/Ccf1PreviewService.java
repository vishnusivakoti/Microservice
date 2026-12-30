package com.billavenue.bbps.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.billavenue.bbps.dto.Ccf1PreviewRequest;
import com.billavenue.bbps.dto.Ccf1PreviewResponse;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillerInfoRepository;

/**
 * CCF1 fee preview — additive route (audit §8, user-approved 2026-12-29):
 * the retailer sees the convenience fee <b>before</b> collecting cash, and
 * the quote is re-verified implicitly at payment time because both paths
 * share the same category resolver and fee sourcing.
 *
 * <p>Category resolution and fee sourcing are byte-for-byte the payment
 * path's logic: {@link CCF1CalculationService#resolveMandatoryCategory}
 * (MDM category first, ID-prefix fallback) + {@link
 * CCF1CalculationService#quote} (MDM {@code <interchangeFeeCCF1>} block
 * first, doc defaults 3581–3582 otherwise).</p>
 */
@Service
public class Ccf1PreviewService {

    private static final Logger log = LoggerFactory.getLogger(Ccf1PreviewService.class);

    private final BillerInfoRepository billerInfoRepository;
    private final CCF1CalculationService ccf1CalculationService;

    /**
     * @param billerInfoRepository cached MDM biller rows
     * @param ccf1CalculationService fee math + category resolver
     */
    public Ccf1PreviewService(final BillerInfoRepository billerInfoRepository,
                              final CCF1CalculationService ccf1CalculationService) {
        this.billerInfoRepository = billerInfoRepository;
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
        final Optional<BillerInfo> info = billerInfoRepository.findById(billerId);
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
        final CCF1CalculationService.FeeQuote quote =
                ccf1CalculationService.quote(amount, mdmRawXml);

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
