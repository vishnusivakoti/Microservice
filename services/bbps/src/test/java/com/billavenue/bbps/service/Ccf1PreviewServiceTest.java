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

/**
 * Unit tests for {@link Ccf1PreviewService} — input contract (400 via
 * {@link BillAvenueException}), the shared cache→MDM resolution, MDM-fee-only
 * sourcing, the MDM-category-first applicability rule (audit P1) and the
 * non-mandatory shape. Fee math itself is pinned in
 * {@code CCF1CalculationServiceTest}.
 */
@ExtendWith(MockitoExtension.class)
class Ccf1PreviewServiceTest {

    @Mock
    private BillerInfoService billerInfoService;

    private Ccf1PreviewService service;

    @BeforeEach
    void setUp() {
        service = new Ccf1PreviewService(billerInfoService,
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
        when(billerInfoService.resolveAndPersist("PREP00000NAT8K"))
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
    void preview_uncachedBiller_withoutFeeBlock_isRefused() {
        // remediation guide §4/§5 (2026-12-30): no generic fee quote. An
        // uncached biller whose MDM refresh brought no usable
        // <interchangeFeeCCF1> block is refused with the configuration
        // error instead of being quoted the doc's example fees — the CU
        // rejects those with E086 anyway (STAT: 259 vs 118).
        when(billerInfoService.resolveAndPersist("PREP00000NAT8K"))
                .thenReturn(Optional.empty());

        final BillAvenueException ex = assertThrows(BillAvenueException.class,
                () -> service.preview(request("PREP00000NAT8K", 10000L)));
        assertTrue(ex.getMessage().contains("CCF1 configuration unavailable"),
                "the failure must name the configuration problem: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("PREP00000NAT8K"),
                "the failure must name the biller: " + ex.getMessage());
    }

    @Test
    void preview_nonMandatoryBiller_noFeeQuoted() {
        final BillerInfo biller = new BillerInfo();
        biller.setBillerId("DELECTRICITY01");
        biller.setBillerCategory("Electricity");
        when(billerInfoService.resolveAndPersist("DELECTRICITY01"))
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
