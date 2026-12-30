package com.billavenue.bbps.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import lombok.Data;

/**
 * BillAvenue upstream configuration — legacy-identical
 * ({@code com.OneIndiaPay.config.BillAvenueConfig}): prefix {@code billavenue},
 * same field names (env-supplied secrets, see application.properties), and the
 * same endpoint path defaults.
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "billavenue")
public class BillAvenueConfig {

    private String agentId;
    private String accessCode;
    private String workingKey;
    private String instituteId;
    private String iv;
    private String baseUrl;

    /** Biller id of the legacy {@code GET /test/biller-info} endpoint (config, not code). */
    private String testBillerId = "OTME00005XXZ43";

    // --- Legacy test/bill-fetch literals moved out of code (🔧 approved) -----
    // Legacy hardcoded these in BillFetchController; config keeps them out of
    // source (PII rule) and overridable per environment.

    /** Mobile of the legacy {@code GET /test/bill-fetch/{billerId}/{customerId}} route. */
    private String testFetchMobile;

    /** Email of the test bill-fetch route. */
    private String testFetchEmail;

    /** Aadhaar of the test bill-fetch route. */
    private String testFetchAdhaar;

    /** PAN of the test bill-fetch route. */
    private String testFetchPan;

    // --- Default agent-device values (legacy literals → config, 🔧) ---------
    // Used when the client omits ip/mac; the document allows default MACs
    // (BBPS v2.8.5 mac element: "else default values as depicted can be passed").

    /** Default device IP when the request omits {@code agentDeviceInfo.ip}. */
    private String defaultDeviceIp;

    /** Default device MAC when the request omits {@code agentDeviceInfo.mac}. */
    private String defaultDeviceMac;

    /** API endpoint paths (defaults match legacy exactly). */
    private Endpoints endpoints = new Endpoints();

    /**
     * Upstream endpoint paths under {@code billavenue.base-url}.
     */
    @Data
    public static class Endpoints {
        private String billerInfo = "/extMdmCntrl/mdmRequestNew/xml";
        private String billFetch = "/extBillCntrl/billFetchRequest/xml";
        private String billPayment = "/extBillPayCntrl/billPayRequest/xml";
        private String transactionStatus = "/transactionStatus/fetchInfo/xml";
        private String complaintRegister = "/extComplaints/register/xml";
        private String complaintTrack = "/extComplaints/track/xml";
        private String billValidation = "/extBillValCntrl/billValidationRequest/xml";
        private String planPull = "/extPlanMDM/planMdmRequest/xml";
        private String depositEnquiry = "/enquireDeposit/fetchDetails/xml";
        // Prepaid Recharge (v2.4.1) — legacy called the JSON variants
        // (PrepaidService.java:57/120/183 — raw literals in legacy)
        private String mnp = "/extMnp/mnpRequest/json";
        private String rechargePlans = "/extFetchPlans/fetchPlansRequest/json";
        private String prepaidValidation = "/prepaidRechargeValidation/prepaidRechargeValidationRequest/json";
    }
}
