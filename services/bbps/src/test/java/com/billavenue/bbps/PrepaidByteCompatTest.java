package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import com.billavenue.bbps.dto.MnpRequest;
import com.billavenue.bbps.dto.MnpResponse;
import com.billavenue.bbps.dto.PrepaidRechargeValidationRequest;
import com.billavenue.bbps.dto.PrepaidRechargeValidationResponse;
import com.billavenue.bbps.dto.RechargePlanRequest;
import com.billavenue.bbps.dto.RechargePlanResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Byte-compat pins for the Prepaid Recharge slice (doc
 * {@code Prepaid-Recharge-v2.4.1.txt}): request serializations byte-equal to
 * the doc JSON samples (spaces stripped — Jackson emits none), response
 * parses of the doc samples, and reserializations pinned to the legacy
 * declaration order with {@code null} envelope fields.
 */
class PrepaidByteCompatTest {

    private final ObjectMapper mapper = new ObjectMapper();

    // --- 2. MNP (doc 2.5 / 2.6) ---------------------------------------------

    @Test
    void mnp_request_jsonBytes_matchDoc25() throws Exception {
        final MnpRequest request = new MnpRequest();
        request.setCorporateNo("2019051411574824530744522");
        request.setMobileNo("9045216672");
        request.setSystemReferenceNo("CC01ABD87677");
        request.setAPIChecksum("4bfa342153e35432bfd6c0b60ebf5d4a");

        // doc 2.5 with the doc's spacing removed
        assertEquals("{\"CorporateNo\":\"2019051411574824530744522\","
                + "\"MobileNo\":\"9045216672\","
                + "\"SystemReferenceNo\":\"CC01ABD87677\","
                + "\"APIChecksum\":\"4bfa342153e35432bfd6c0b60ebf5d4a\"}",
                mapper.writeValueAsString(request));
    }

    @Test
    void mnp_response_parseDoc26_reserialize_declarationOrderWithNulls()
            throws Exception {
        final String docSample = "{\"MobileNo\": \"9045216672\", "
                + "\"SystemReferenceNo\": \"CC01ABD87677\", "
                + "\"CorpRefNo\": \"SMNP0000044445\", "
                + "\"CurrentOperator\": \"DOCOMO\", "
                + "\"CurrentLocation\": \"Uttar Pradesh (West)\", "
                + "\"PreviousOperator\": \"\", \"PreviousLocation\": \"\", "
                + "\"Ported\": false, \"Charged\": \"0.0500\", "
                + "\"Error\": \"\"}";

        final MnpResponse response = mapper.readValue(docSample, MnpResponse.class);

        assertEquals("SMNP0000044445", response.getCorpRefNo());
        assertEquals(Boolean.FALSE, response.getPorted());
        assertEquals("0.0500", response.getCharged());
        assertEquals("", response.getError());

        // legacy declaration order; the doc sample has no envelope fields →
        // they serialize as null (legacy parity)
        assertEquals("{\"responseCode\":null,\"responseReason\":null,"
                + "\"errorInfo\":null,\"MobileNo\":\"9045216672\","
                + "\"SystemReferenceNo\":\"CC01ABD87677\","
                + "\"CorpRefNo\":\"SMNP0000044445\","
                + "\"CurrentOperator\":\"DOCOMO\","
                + "\"CurrentLocation\":\"Uttar Pradesh (West)\","
                + "\"PreviousOperator\":\"\",\"PreviousLocation\":\"\","
                + "\"Ported\":false,\"Charged\":\"0.0500\",\"Error\":\"\"}",
                mapper.writeValueAsString(response));
    }

    // --- 3. Recharge Plans (doc 3.5 / 3.6) ----------------------------------

    @Test
    void plans_request_jsonBytes_matchDoc35() throws Exception {
        final RechargePlanRequest request = new RechargePlanRequest();
        request.setBillerId("BILAVVODA00001");
        request.setCircle("MUMBAI");

        // doc 3.5 (the doc's XML sample 3.2 is malformed — stray <billerId>;
        // the JSON shape is what legacy sends)
        assertEquals("{\"billerId\":\"BILAVVODA00001\",\"circle\":\"MUMBAI\"}",
                mapper.writeValueAsString(request));
    }

    @Test
    void plans_response_parseDoc36PascalCase_reserializesLowercase() throws Exception {
        // doc 3.6 uses PascalCase plan keys ("Amount", "Description", …) while
        // the doc's XML sample 3.3 and legacy use lowercase — the DTO accepts
        // BOTH (JsonAlias superset) and always serializes lowercase
        final String docSample = "{\"responseCode\": \"000\", "
                + "\"responseReason\": \"Success\", \"rechargePlan\": { "
                + "\"rechargePlansDetails\": [ "
                + "{\"Amount\": \"22\", "
                + "\"Description\": \"Get 1 GB Data. No Service Validity.\", "
                + "\"LocationName\": \"Mumbai\", \"PlanName\": \"Data\", "
                + "\"ServiceProviderName\": \"Vi\", \"Talktime\": \"0.00\", "
                + "\"Validity\": \"1 Day\"}, "
                + "{\"Amount\": \"33\", "
                + "\"Description\": \"Get 2 GB Data. No Service Validity.\", "
                + "\"LocationName\": \"Mumbai\", \"PlanName\": \"Data\", "
                + "\"ServiceProviderName\": \"Vi\", \"Talktime\": \"0.00\", "
                + "\"Validity\": \"2 Days\"} ] } }";

        final RechargePlanResponse response =
                mapper.readValue(docSample, RechargePlanResponse.class);

        assertEquals("000", response.getResponseCode());
        assertEquals(2, response.getRechargePlan().getRechargePlansDetails().size());
        assertEquals("22",
                response.getRechargePlan().getRechargePlansDetails().get(0).getAmount());
        assertEquals("2 Days",
                response.getRechargePlan().getRechargePlansDetails().get(1).getValidity());

        // reserialization = lowercase keys, legacy declaration order,
        // errorInfo present-but-null
        assertEquals("{\"responseCode\":\"000\",\"responseReason\":\"Success\","
                + "\"rechargePlan\":{\"rechargePlansDetails\":["
                + "{\"amount\":\"22\","
                + "\"description\":\"Get 1 GB Data. No Service Validity.\","
                + "\"locationName\":\"Mumbai\",\"planName\":\"Data\","
                + "\"serviceProviderName\":\"Vi\",\"talktime\":\"0.00\","
                + "\"validity\":\"1 Day\"},"
                + "{\"amount\":\"33\","
                + "\"description\":\"Get 2 GB Data. No Service Validity.\","
                + "\"locationName\":\"Mumbai\",\"planName\":\"Data\","
                + "\"serviceProviderName\":\"Vi\",\"talktime\":\"0.00\","
                + "\"validity\":\"2 Days\"}]},\"errorInfo\":null}",
                mapper.writeValueAsString(response));
    }

    @Test
    void plans_response_alsoAcceptsLowercaseWire_xmlSampleShape() throws Exception {
        // the XML sample 3.3 shape (lowercase) must parse identically — the
        // live CU's actual casing is unknown until the live probe
        final String lowercase = "{\"responseCode\":\"000\","
                + "\"responseReason\":\"Success\",\"rechargePlan\":{"
                + "\"rechargePlansDetails\":[{\"amount\":\"22\","
                + "\"description\":\"x\",\"locationName\":\"Mumbai\","
                + "\"planName\":\"Data\",\"serviceProviderName\":\"Vi\","
                + "\"talktime\":\"0.00\",\"validity\":\"1 Day\"}]}}";

        final RechargePlanResponse response =
                mapper.readValue(lowercase, RechargePlanResponse.class);

        assertEquals("22",
                response.getRechargePlan().getRechargePlansDetails().get(0).getAmount());
    }

    // --- 4. Prepaid Validation (doc 4.5 / 4.6) ------------------------------

    @Test
    void validation_request_jsonBytes_stringsVsDocNumbers_gapPinned()
            throws Exception {
        final PrepaidRechargeValidationRequest request =
                new PrepaidRechargeValidationRequest();
        request.setAgentId("CC01CC01513515340681");
        request.setBillerId("BILAVAIRTEL001");
        request.setRechargeAmount("1000");
        request.setInputParam("9922955000");
        request.setIsSpecial("N");

        // legacy sends STRINGS (PrepaidRechargeValidationRequest fields)
        final String ours = mapper.writeValueAsString(request);
        assertEquals("{\"agentId\":\"CC01CC01513515340681\","
                + "\"billerId\":\"BILAVAIRTEL001\","
                + "\"rechargeAmount\":\"1000\","
                + "\"inputParam\":\"9922955000\","
                + "\"isSpecial\":\"N\"}", ours);

        // DOC GAP (pinned): doc 4.5 shows bare numbers (rechargeAmount 1000,
        // inputParam 9922955000) — legacy never sent numbers, we keep legacy
        final String docSample = "{\"agentId\": \"CC01CC01513515340681\", "
                + "\"billerId\": \"BILAVAIRTEL001\", "
                + "\"rechargeAmount\": 1000, "
                + "\"inputParam\": 9922955000, "
                + "\"isSpecial\": \"N\"}".replace(" ", "");
        assertNotEquals(docSample, ours,
                "doc numeric vs legacy string — gap intentionally kept");
    }

    @Test
    void validation_response_parseDoc46_reserialize_declarationOrderWithNulls()
            throws Exception {
        final String docSample = "{\"responseCode\": \"000\", "
                + "\"responseReason\": \"Successful\", "
                + "\"refId\": \"XYZVAL40MNPREQ0000SSJ00000000000A02\", "
                + "\"txnRefId\": \"CC013255BAAB00061173\", "
                + "\"inputParam\": \"9922955000\", "
                + "\"agentId\": \"CC01CC01513515340681\", "
                + "\"rechargeAmount\": \"1000\"}";

        final PrepaidRechargeValidationResponse response =
                mapper.readValue(docSample, PrepaidRechargeValidationResponse.class);

        assertEquals("XYZVAL40MNPREQ0000SSJ00000000000A02", response.getRefId());
        assertEquals("CC013255BAAB00061173", response.getTxnRefId());
        assertEquals("1000", response.getRechargeAmount());

        // legacy declaration order; errorInfo absent in the doc sample → null
        assertEquals("{\"responseCode\":\"000\","
                + "\"responseReason\":\"Successful\","
                + "\"refId\":\"XYZVAL40MNPREQ0000SSJ00000000000A02\","
                + "\"txnRefId\":\"CC013255BAAB00061173\","
                + "\"inputParam\":\"9922955000\","
                + "\"agentId\":\"CC01CC01513515340681\","
                + "\"rechargeAmount\":\"1000\",\"errorInfo\":null}",
                mapper.writeValueAsString(response));
    }

    @Test
    void validation_errorResponse_parseErrorInfo() throws Exception {
        // doc 4.8 element table: errorInfo/error/errorCode/errorMessage
        final String errorSample = "{\"responseCode\":\"200\","
                + "\"responseReason\":\"Failure\",\"errorInfo\":{\"error\":["
                + "{\"errorCode\":\"PRE10\","
                + "\"errorMessage\":\"Invalid Mobile / Subscriber No\"}]}}";

        final PrepaidRechargeValidationResponse response =
                mapper.readValue(errorSample, PrepaidRechargeValidationResponse.class);

        assertEquals("200", response.getResponseCode());
        assertEquals("PRE10", response.getErrorInfo().getError().get(0).getErrorCode());
    }
}
