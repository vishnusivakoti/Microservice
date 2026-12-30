package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.billavenue.bbps.dto.Ccf1PreviewRequest;
import com.billavenue.bbps.dto.Ccf1PreviewResponse;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillerInfoRepository;

/**
 * Unit tests for {@link Ccf1PreviewService} — input contract (400 via
 * {@link BillAvenueException}), MDM-vs-default fee sourcing, the
 * MDM-category-first applicability rule (audit P1) and the non-mandatory
 * shape. Fee math itself is pinned in {@code CCF1CalculationServiceTest}.
 */
@ExtendWith(MockitoExtension.class)
class Ccf1PreviewServiceTest {

    @Mock
    private BillerInfoRepository billerInfoRepository;

    private Ccf1PreviewService service;

    @BeforeEach
    void setUp() {
        service = new Ccf1PreviewService(billerInfoRepository,
                new CCF1CalculationService());
    }

    private Ccf1PreviewRequest request(final String billerId, final Long amount) {
        final Ccf1PreviewRequest request = new Ccf1PreviewRequest();
        request.setBillerId(billerId);
        request.setAmount(amount);
        return request;
    }

    @Test
    void preview_missingBillerId_throws400() {
        assertThrows(BillAvenueException.class,
                () -> service.preview(request(null, 15000L)));
        assertThrows(BillAvenueException.class,
                () -> service.preview(request("  ", 15000L)));
        assertThrows(BillAvenueException.class, () -> service.preview(null));
    }

    @Test
    void preview_missingOrNonPositiveAmount_throws400() {
        assertThrows(BillAvenueException.class,
                () -> service.preview(request("PREP00000NAT8K", null)));
        assertThrows(BillAvenueException.class,
                () -> service.preview(request("PREP00000NAT8K", 0L)));
        assertThrows(BillAvenueException.class,
                () -> service.preview(request("PREP00000NAT8K", -5L)));
    }

    @Test
    void preview_mandatoryBiller_withMdmFees_quotesMdmFee() {
        // live UAT values: PREP00000NAT8K category "Prepaid Meter",
        // MDM flatFee 500 / 0.00% → 590 incl. GST, total 15590
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("PREP00000NAT8K");
        biller.setBillerCategory("Prepaid Meter");
        biller.setRawResponse("<billerInfoResponse><biller><interchangeFeeCCF1>"
                + "<flatFee>500</flatFee><percentFee>0.00</percentFee>"
                + "</interchangeFeeCCF1></biller></billerInfoResponse>");
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.of(biller));

        final Ccf1PreviewResponse response =
                service.preview(request("PREP00000NAT8K", 15000L));

        assertTrue(response.isCcf1Mandatory());
        assertEquals("Prepaid Meter", response.getBillerCategory());
        assertEquals("500", response.getFlatFee());
        assertEquals("0.0", response.getPercentFee());
        assertEquals("MDM", response.getFeeSource());
        assertEquals("590", response.getCcf1());
        assertEquals(15590L, response.getTotalAmount());
        assertEquals(15000L, response.getAmount());
    }

    @Test
    void preview_uncachedPrepBiller_prefixFallback_defaultsQuote() {
        // not cached → MDM category unavailable → STAT/PREP/NATI prefix
        // fallback; no MDM fee block → doc defaults (100 / 1.2)
        when(billerInfoRepository.findById("PREP00000NAT8K"))
                .thenReturn(Optional.empty());

        final Ccf1PreviewResponse response =
                service.preview(request("PREP00000NAT8K", 10000L));

        assertTrue(response.isCcf1Mandatory());
        // prefix-resolved category is reported even when MDM is unavailable
        assertEquals("Prepaid Meter", response.getBillerCategory());
        assertEquals("DEFAULT", response.getFeeSource());
        assertEquals("259", response.getCcf1()); // doc worked example 3613–3621
        assertEquals(10259L, response.getTotalAmount());
    }

    @Test
    void preview_nonMandatoryBiller_noFeeQuoted() {
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("DELECTRICITY01");
        biller.setBillerCategory("Electricity");
        when(billerInfoRepository.findById("DELECTRICITY01"))
                .thenReturn(Optional.of(biller));

        final Ccf1PreviewResponse response =
                service.preview(request("DELECTRICITY01", 7070000L));

        assertFalse(response.isCcf1Mandatory());
        assertEquals("Electricity", response.getBillerCategory());
        assertNull(response.getCcf1());
        assertNull(response.getFeeSource());
        assertNull(response.getFlatFee());
        assertEquals(7070000L, response.getTotalAmount());
    }
}
