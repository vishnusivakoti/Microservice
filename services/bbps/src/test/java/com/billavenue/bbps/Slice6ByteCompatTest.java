package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.BillValidationRequest;
import com.billavenue.bbps.dto.BillValidationResponse;
import com.billavenue.bbps.dto.PlanPullRequest;
import com.billavenue.bbps.dto.PlanPullResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Byte-compat pins for slice 6 (bill-validation + plan-pull) against the
 * <b>document</b> samples — BBPS v2.8.5 is the sole coding reference:
 *
 * <ul>
 *   <li>request marshal byte-exact vs doc samples 3081–3111 (validation) and
 *       3290–3292 (plan pull) — element order, null omission, no XML
 *       declaration;</li>
 *   <li>response JSON byte-exact vs doc samples 3124–3159 (validation
 *       success/failure) and 3296–3338 (plan pull) — key order = <b>legacy
 *       DTO declaration order</b>, nulls included (legacy ObjectMapper);</li>
 *   <li>two pinned <b>doc-vs-legacy gaps</b>: the validation response
 *       re-marshals in legacy declaration order (doc XML sample puts
 *       responseCode first), and {@code BillerPlanInfo} emits planType before
 *       planInfo while the doc JSON sample (3236–3250) shows the reverse;
 *       {@code amountInRupees} stays a string (doc JSON 3363 shows a bare
 *       number);</li>
 *   <li>XML round-trip for plan-pull (doc order == legacy declaration order
 *       there).</li>
 * </ul>
 *
 * <p>A live legacy-capture comparison runs at deploy time (read-only probes:
 * validation with an invalid biller, plan-pull for a biller with no plans →
 * error paths).</p>
 */
class Slice6ByteCompatTest {

    // --- fixtures from the doc -------------------------------------------------

    /** Doc validation request sample (3081–3111), declaration stripped. */
    private static final String DOC_VALIDATION_REQ =
            "<billValidationRequest>"
            + "<agentId>CC01CC01513515340681</agentId>"
            + "<billerId>OTNS00005XXZ43</billerId>"
            + "<inputParams>"
            + "<input><paramName>a</paramName><paramValue>10</paramValue></input>"
            + "<input><paramName>a b</paramName><paramValue>20</paramValue></input>"
            + "<input><paramName>a b c</paramName><paramValue>30</paramValue></input>"
            + "<input><paramName>a b c d</paramName><paramValue>40</paramValue></input>"
            + "<input><paramName>a b c d e</paramName><paramValue>50</paramValue></input>"
            + "</inputParams></billValidationRequest>";

    /** Doc plan-pull request sample (3289–3292), declaration stripped. */
    private static final String DOC_PLAN_REQ =
            "<planDetailsRequest>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<billerId>ZEE500000NAT01</billerId>"
            + "</planDetailsRequest>";

    /** Doc validation success response (3124–3150), declaration stripped. */
    private static final String DOC_VALIDATION_SUCCESS_XML =
            "<billValidationResponse>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>Successful</responseReason>"
            + "<complianceCode></complianceCode>"
            + "<complianceReason></complianceReason>"
            + "<approvalRefNo>AB123456</approvalRefNo>"
            + "<additionalInfo>"
            + "<info><infoName>a</infoName><infoValue>10</infoValue></info>"
            + "<info><infoName>a b</infoName><infoValue>20</infoValue></info>"
            + "<info><infoName>a b c</infoName><infoValue>30</infoValue></info>"
            + "</additionalInfo>"
            + "</billValidationResponse>";

    /** Doc validation failure response (3153–3159), declaration stripped. */
    private static final String DOC_VALIDATION_FAILURE_XML =
            "<billValidationResponse>"
            + "<responseCode>200</responseCode>"
            + "<responseReason>Failure</responseReason>"
            + "<complianceCode>BVR001</complianceCode>"
            + "<complianceReason>Incorrect / invalid customer account</complianceReason>"
            + "</billValidationResponse>";

    /** Doc plan-pull success response (3296–3338), declaration stripped. */
    private static final String DOC_PLAN_SUCCESS_XML =
            "<planDetailsResponse>"
            + "<responseCode>000</responseCode>"
            + "<planDetails>"
            + "<planId>1</planId>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<categoryType>Type</categoryType>"
            + "<categorySubType>Sub type</categorySubType>"
            + "<amountInRupees>500.0</amountInRupees>"
            + "<planDesc>Plan desc</planDesc>"
            + "<planAddnlInfo><paramTag>"
            + "<paramName> Plan duration</paramName><paramValue>10 days</paramValue>"
            + "</paramTag></planAddnlInfo>"
            + "<effectiveFrom>2021-12-27</effectiveFrom>"
            + "<effectiveTo>2022-12-27</effectiveTo>"
            + "<status>ACTIVE</status>"
            + "</planDetails>"
            + "<planDetails>"
            + "<planId>12</planId>"
            + "<billerId>DISH00000NAT01</billerId>"
            + "<categoryType>Type 2</categoryType>"
            + "<categorySubType>Sub type</categorySubType>"
            + "<amountInRupees>800.0</amountInRupees>"
            + "<planDesc>Plan desc 2</planDesc>"
            + "<planAddnlInfo><paramTag>"
            + "<paramName>Plan duration</paramName><paramValue>20 days</paramValue>"
            + "</paramTag></planAddnlInfo>"
            + "<effectiveFrom>2021-12-27</effectiveFrom>"
            + "<effectiveTo>2022-12-27</effectiveTo>"
            + "<status>DEACTIVATED</status>"
            + "</planDetails>"
            + "</planDetailsResponse>";

    /** Legacy declaration order for the validation success response. */
    private static final String EXPECTED_VALIDATION_SUCCESS_JSON =
            "{\"approvalRefNo\":\"AB123456\",\"responseCode\":\"000\","
            + "\"responseReason\":\"Successful\",\"complianceCode\":\"\","
            + "\"complianceReason\":\"\","
            + "\"additionalInfo\":{\"info\":["
            + "{\"infoName\":\"a\",\"infoValue\":\"10\"},"
            + "{\"infoName\":\"a b\",\"infoValue\":\"20\"},"
            + "{\"infoName\":\"a b c\",\"infoValue\":\"30\"}]},"
            + "\"billerPlanResponseParam\":null,\"errorInfo\":null}";

    private static final String EXPECTED_VALIDATION_FAILURE_JSON =
            "{\"approvalRefNo\":null,\"responseCode\":\"200\","
            + "\"responseReason\":\"Failure\",\"complianceCode\":\"BVR001\","
            + "\"complianceReason\":\"Incorrect / invalid customer account\","
            + "\"additionalInfo\":null,\"billerPlanResponseParam\":null,"
            + "\"errorInfo\":null}";

    /** Legacy declaration order — plan pull (doc 3296–3338). */
    private static final String EXPECTED_PLAN_SUCCESS_JSON =
            "{\"responseCode\":\"000\",\"planDetails\":["
            + "{\"planId\":\"1\",\"billerId\":\"DISH00000NAT01\","
            + "\"categoryType\":\"Type\",\"categorySubType\":\"Sub type\","
            + "\"amountInRupees\":\"500.0\",\"planDesc\":\"Plan desc\","
            + "\"planAddnlInfo\":{\"paramTag\":["
            + "{\"paramName\":\" Plan duration\",\"paramValue\":\"10 days\"}]},"
            + "\"effectiveFrom\":\"2021-12-27\",\"effectiveTo\":\"2022-12-27\","
            + "\"status\":\"ACTIVE\"},"
            + "{\"planId\":\"12\",\"billerId\":\"DISH00000NAT01\","
            + "\"categoryType\":\"Type 2\",\"categorySubType\":\"Sub type\","
            + "\"amountInRupees\":\"800.0\",\"planDesc\":\"Plan desc 2\","
            + "\"planAddnlInfo\":{\"paramTag\":["
            + "{\"paramName\":\"Plan duration\",\"paramValue\":\"20 days\"}]},"
            + "\"effectiveFrom\":\"2021-12-27\",\"effectiveTo\":\"2022-12-27\","
            + "\"status\":\"DEACTIVATED\"}],\"errorInfo\":null}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String marshal(final Object value, final Class<?> clazz) {
        try {
            final JAXBContext context = JAXBContext.newInstance(clazz);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
            final StringWriter writer = new StringWriter();
            marshaller.marshal(value, writer);
            return writer.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Object parse(final String xml, final Class<?> clazz) {
        try {
            final JAXBContext context = JAXBContext.newInstance(clazz);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            return clazz.cast(unmarshaller.unmarshal(new StringReader(xml)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // --- request marshal vs doc samples ----------------------------------------

    @Test
    void validationRequest_docSample_byteExact() {
        final BillValidationRequest request = new BillValidationRequest();
        request.setAgentId("CC01CC01513515340681");
        request.setBillerId("OTNS00005XXZ43");
        final BillValidationRequest.InputParams params =
                new BillValidationRequest.InputParams();
        params.setInput(java.util.List.of(
                input("a", "10"), input("a b", "20"), input("a b c", "30"),
                input("a b c d", "40"), input("a b c d e", "50")));
        request.setInputParams(params);

        assertEquals(DOC_VALIDATION_REQ,
                marshal(request, BillValidationRequest.class));
    }

    private BillValidationRequest.Input input(final String n, final String v) {
        final BillValidationRequest.Input input = new BillValidationRequest.Input();
        input.setParamName(n);
        input.setParamValue(v);
        return input;
    }

    @Test
    void planPullRequest_docSample_byteExact() {
        final PlanPullRequest request = new PlanPullRequest();
        request.setBillerId(java.util.List.of("DISH00000NAT01", "ZEE500000NAT01"));

        assertEquals(DOC_PLAN_REQ, marshal(request, PlanPullRequest.class));
    }

    // --- response JSON vs doc samples ------------------------------------------

    @Test
    void validationSuccess_json_byteExact_declarationOrder() throws Exception {
        final BillValidationResponse response = (BillValidationResponse)
                parse(DOC_VALIDATION_SUCCESS_XML, BillValidationResponse.class);
        assertEquals(EXPECTED_VALIDATION_SUCCESS_JSON,
                objectMapper.writeValueAsString(response));
    }

    @Test
    void validationFailure_json_byteExact_declarationOrder() throws Exception {
        final BillValidationResponse response = (BillValidationResponse)
                parse(DOC_VALIDATION_FAILURE_XML, BillValidationResponse.class);
        assertEquals(EXPECTED_VALIDATION_FAILURE_JSON,
                objectMapper.writeValueAsString(response));
    }

    @Test
    void planSuccess_json_byteExact_declarationOrder() throws Exception {
        final PlanPullResponse response = (PlanPullResponse)
                parse(DOC_PLAN_SUCCESS_XML, PlanPullResponse.class);
        assertEquals(EXPECTED_PLAN_SUCCESS_JSON,
                objectMapper.writeValueAsString(response));
    }

    // --- pinned doc-vs-legacy gaps ---------------------------------------------

    @Test
    void validationResponse_remarshal_followsLegacyDeclarationOrder_gap() {
        // Doc XML sample (3124–3150) lists responseCode first, but the legacy
        // DTO declares approvalRefNo first — re-marshal therefore differs from
        // the doc sample in element order (XML parsing is by name, so this is
        // cosmetic; reported as a doc/legacy gap).
        final BillValidationResponse response = (BillValidationResponse)
                parse(DOC_VALIDATION_SUCCESS_XML, BillValidationResponse.class);

        final String remarshaled = marshal(response, BillValidationResponse.class);
        assertEquals(true, remarshaled.startsWith("<billValidationResponse>"
                + "<approvalRefNo>AB123456</approvalRefNo>"
                + "<responseCode>000</responseCode>"), remarshaled);
    }

    @Test
    void planBlock_json_planTypeBeforePlanInfo_legacyOrder_gap() throws Exception {
        // Doc JSON sample (3236–3250) shows planInfo BEFORE planType; the
        // legacy DTO declares planType first — legacy order wins (byte-compat),
        // reported as a doc/legacy gap.
        final BillValidationResponse response = new BillValidationResponse();
        final BillValidationResponse.BillerPlanInfo info =
                new BillValidationResponse.BillerPlanInfo();
        info.setPlanType("RECOMMENDED");
        final BillValidationResponse.Info planInfo =
                new BillValidationResponse.Info();
        planInfo.setInfoName("Plan_Id");
        planInfo.setInfoValue("123");
        info.setPlanInfo(java.util.List.of(planInfo));
        final BillValidationResponse.BillerPlanResponseParam block =
                new BillValidationResponse.BillerPlanResponseParam();
        block.setBillerPlanInfo(java.util.List.of(info));
        response.setBillerPlanResponseParam(block);

        final String json = objectMapper.writeValueAsString(response);
        assertEquals(true, json.contains(
                "\"billerPlanResponseParam\":{\"billerPlanInfo\":[{"
                + "\"planType\":\"RECOMMENDED\","
                + "\"planInfo\":[{\"infoName\":\"Plan_Id\",\"infoValue\":\"123\"}]}]}"),
                json);
    }

    @Test
    void amountInRupees_isString_notNumber_gap() throws Exception {
        // Doc JSON sample (3363) shows a bare number; legacy DTO is String →
        // quoted. Legacy parity wins, reported as a doc/legacy gap.
        final PlanPullResponse response = (PlanPullResponse)
                parse(DOC_PLAN_SUCCESS_XML, PlanPullResponse.class);
        final String json = objectMapper.writeValueAsString(response);
        assertEquals(true, json.contains("\"amountInRupees\":\"500.0\""), json);
        assertEquals(true, json.contains("\"amountInRupees\":\"800.0\""), json);
    }

    // --- envelope byte pins -----------------------------------------------------

    @Test
    void validationEnvelope_json_byteExact() throws Exception {
        final BillValidationResponse response = (BillValidationResponse)
                parse(DOC_VALIDATION_SUCCESS_XML, BillValidationResponse.class);
        final ApiResponse<BillValidationResponse> envelope =
                ApiResponse.success("Bill validation completed successfully", response);
        assertEquals("{\"success\":true,"
                + "\"message\":\"Bill validation completed successfully\","
                + "\"data\":" + EXPECTED_VALIDATION_SUCCESS_JSON + ",\"error\":null}",
                objectMapper.writeValueAsString(envelope));
    }

    @Test
    void planPullEnvelope_json_byteExact() throws Exception {
        final PlanPullResponse response = (PlanPullResponse)
                parse(DOC_PLAN_SUCCESS_XML, PlanPullResponse.class);
        final ApiResponse<PlanPullResponse> envelope =
                ApiResponse.success("Plan details retrieved successfully", response);
        assertEquals("{\"success\":true,"
                + "\"message\":\"Plan details retrieved successfully\","
                + "\"data\":" + EXPECTED_PLAN_SUCCESS_JSON + ",\"error\":null}",
                objectMapper.writeValueAsString(envelope));
    }

    // --- XML round-trip ---------------------------------------------------------

    @Test
    void planPullResponse_roundTripXml_byteExact() {
        final PlanPullResponse response = (PlanPullResponse)
                parse(DOC_PLAN_SUCCESS_XML, PlanPullResponse.class);
        // doc order == legacy declaration order on this route → byte-exact
        assertEquals(DOC_PLAN_SUCCESS_XML,
                marshal(response, PlanPullResponse.class));
    }

    @Test
    void validationResponse_roundTrip_keepsAllElements() {
        final BillValidationResponse response = (BillValidationResponse)
                parse(DOC_VALIDATION_SUCCESS_XML, BillValidationResponse.class);
        final String remarshaled = marshal(response, BillValidationResponse.class);
        // same elements, legacy declaration order (see gap test)
        assertEquals(true, remarshaled.contains("<approvalRefNo>AB123456</approvalRefNo>"));
        assertEquals(true, remarshaled.contains("<complianceCode></complianceCode>"));
        assertEquals(true, remarshaled.contains(
                "<info><infoName>a b c</infoName><infoValue>30</infoValue></info>"));
        assertEquals(true, remarshaled.contains("</billValidationResponse>"));
    }
}
