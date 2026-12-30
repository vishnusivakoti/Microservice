package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link CCF1CalculationService} — the NBBL formula pinned
 * against the doc's own worked example (BBPS v2.8.5 3601–3624: 10000 paise,
 * flatFee 100, percentFee 1.2 → 220 → +18% GST → 259.6 → floored 259) plus
 * the legacy fallback behavior (any failure → {@code "0"}) and the three
 * CCF1 categories (doc 3566–3568).
 */
class CCF1CalculationServiceTest {

    private CCF1CalculationService service;

    @BeforeEach
    void setUp() {
        service = new CCF1CalculationService();
    }

    @Test
    void docExample_10000_paisa_flat100_percent1_2_is259() {
        // doc 3608–3621: CCF1 = (10000 * 1.2 / 100) + 100 = 220;
        // 220 + (220 * 18 / 100) = 259.6 → floor → 259
        assertEquals("259", service.calculateCCF1WithGST("10000", "100", "1.2"));
    }

    @Test
    void gstIsFloored_notRounded_docNote3623() {
        // 10050 → (10050*1.2/100)+100 = 220.6 → *1.18 = 260.308 → floor 260
        assertEquals("260", service.calculateCCF1WithGST("10050", "100", "1.2"));
        // A value whose floor differs from rounding: 10001 → 220.012 → 259.614…
        // → floor 259 (rounding would give 260) — proves truncation, not rounding
        assertEquals("259", service.calculateCCF1WithGST("10001", "100", "1.2"));
    }

    @Test
    void zeroFees_returnsZero() {
        assertEquals("0", service.calculateCCF1WithGST("10000", "0", "0"));
    }

    @Test
    void invalidInput_returnsZero_legacyFallback() {
        // legacy catch → "0" (CCF1CalculationService lines 42–45)
        assertEquals("0", service.calculateCCF1WithGST("not-a-number", "100", "1.2"));
        assertEquals("0", service.calculateCCF1WithGST("10000", "x", "1.2"));
        assertEquals("0", service.calculateCCF1WithGST(null, "100", "1.2"));
    }

    @Test
    void calculateCCF1_usesDefaultFees_flat100_percent1_2() {
        // legacy signature ignores the category and uses the doc MDM example
        // defaults (3581–3582): flatFee 100, percentFee 1.2
        assertEquals(259L, service.calculateCCF1("NCMC Recharge", 10000L));
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L));
        assertEquals(259L, service.calculateCCF1("National Pension System", 10000L));
    }

    @Test
    void requiresCCF1_threeDocCategories_only() {
        // doc 3566–3568
        assertTrue(service.requiresCCF1("NCMC Recharge"));
        assertTrue(service.requiresCCF1("Prepaid Meter"));
        assertTrue(service.requiresCCF1("National Pension System"));
        // case-insensitive (legacy equalsIgnoreCase)
        assertTrue(service.requiresCCF1("ncmc recharge"));
        assertFalse(service.requiresCCF1("Electricity"));
        assertFalse(service.requiresCCF1("Recharge"));
        assertFalse(service.requiresCCF1(null));
    }

    // --- MDM fee override (doc 3570–3585: fees are per-biller) ---------------

    @Test
    void calculateCCF1_withMdmXml_usesBillerFees() {
        // live UAT 2026-12-28: PREP00000NAT8K MDM flatFee 500 / percentFee
        // 0.00 → 500 + 18% GST = 590 (the default-fee 330 → E086 mismatch)
        final String mdm = "<billerInfoResponse><biller><interchangeFeeCCF1>"
                + "<feeCode>CCF1</feeCode><feeDirection>C2B</feeDirection>"
                + "<flatFee>500</flatFee><percentFee>0.00</percentFee>"
                + "<feeMinAmt>1</feeMinAmt><feeMaxAmt>999999999</feeMaxAmt>"
                + "</interchangeFeeCCF1></biller></billerInfoResponse>";
        assertEquals(590L, service.calculateCCF1("Prepaid Meter", 15000L, mdm));
    }

    @Test
    void calculateCCF1_withMdmXml_prettyPrintedWhitespace_parses() {
        // the stored raw_response is pretty-printed with newlines/indentation
        final String mdm = "<billerInfoResponse>\n  <biller>\n"
                + "    <interchangeFeeCCF1>\n"
                + "      <flatFee>100</flatFee>\n"
                + "      <percentFee>1.2</percentFee>\n"
                + "    </interchangeFeeCCF1>\n  </biller>\n</billerInfoResponse>";
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L, mdm));
    }

    @Test
    void calculateCCF1_mdmXmlMissingOrMalformed_fallsBackToDefaults() {
        // no block / no tags / unparseable fee / null xml → shared defaults
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L,
                "<billerInfoResponse><biller/></billerInfoResponse>"));
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L,
                "<interchangeFeeCCF1><feeCode>CCF1</feeCode>"
                        + "</interchangeFeeCCF1>"));
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L,
                "<interchangeFeeCCF1><flatFee>abc</flatFee>"
                        + "<percentFee>1.2</percentFee></interchangeFeeCCF1>"));
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L, null));
        assertEquals(259L, service.calculateCCF1("Prepaid Meter", 10000L, ""));
    }

    // --- MDM-category routing (audit P1, user-approved 2026-12-29) -----------

    @Test
    void resolveMandatoryCategory_mdmCategoryWins_overIdPrefix() {
        // doc 3566–3568: applicability is by CATEGORY — a cached MDM row
        // whose category is mandatory auto-calcs even without a matching prefix…
        assertEquals("Prepaid Meter",
                service.resolveMandatoryCategory("Prepaid Meter", "XYZ00000NAT01"));
        assertEquals("NCMC Recharge",
                service.resolveMandatoryCategory("NCMC Recharge", "DELECTRICITY01"));
        // …and a matching prefix is OVERRULED when MDM says otherwise
        // (ID contains PREP but the biller is a DTH biller → no auto-calc)
        assertNull(service.resolveMandatoryCategory("DTH", "PREP00000NAT8K"));
        assertNull(service.resolveMandatoryCategory("Electricity", "STAT00001NATUM"));
    }

    @Test
    void resolveMandatoryCategory_mdmCategoryCaseInsensitive_returnsCanonical() {
        assertEquals("Prepaid Meter",
                service.resolveMandatoryCategory("prepaid meter", "X1"));
        assertEquals("National Pension System",
                service.resolveMandatoryCategory("national pension system", "X2"));
        assertEquals("NCMC Recharge",
                service.resolveMandatoryCategory(" NCMC Recharge ", "X3"));
    }

    @Test
    void resolveMandatoryCategory_noMdmCategory_fallsBackToPrefix() {
        // uncached biller (null) or cached row without a category (blank)
        assertEquals("Prepaid Meter", service.resolveMandatoryCategory(null, "PREP00000NAT8K"));
        assertEquals("Prepaid Meter", service.resolveMandatoryCategory("  ", "PREP00000NAT8K"));
        assertEquals("NCMC Recharge", service.resolveMandatoryCategory(null, "STAT00001NATUM"));
        assertEquals("National Pension System", service.resolveMandatoryCategory(null, "NATI00027NATIS"));
        assertNull(service.resolveMandatoryCategory(null, "DELECTRICITY01"));
        assertNull(service.resolveMandatoryCategory(null, null));
    }

    // --- fee quote (preview endpoint, audit §8) --------------------------------

    @Test
    void quote_mdmBlockPresent_reportsMdmFees() {
        final String mdm = "<billerInfoResponse><biller><interchangeFeeCCF1>"
                + "<flatFee>500</flatFee><percentFee>0.00</percentFee>"
                + "</interchangeFeeCCF1></biller></billerInfoResponse>";
        final CCF1CalculationService.FeeQuote quote = service.quote(15000L, mdm);
        assertEquals("500", quote.flatFee());
        assertEquals("0.0", quote.percentFee());
        assertEquals("590", quote.ccf1());
        assertTrue(quote.fromMdm());
        assertEquals(15000L, quote.amount());
    }

    @Test
    void quote_noMdmBlock_reportsDefaults() {
        final CCF1CalculationService.FeeQuote quote = service.quote(15000L, null);
        assertEquals("100", quote.flatFee());
        assertEquals("1.2", quote.percentFee());
        assertEquals("330", quote.ccf1()); // (15000*1.2/100+100)*1.18 = 330.4 → 330
        assertFalse(quote.fromMdm());
    }
}
