package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.TransactionStatusRequest;
import com.billavenue.bbps.dto.TransactionStatusResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Byte-compat pins for Transaction Status (slice 4) against the <b>document</b>
 * samples — BBPS v2.8.5 is the sole coding reference:
 *
 * <ul>
 *   <li>request marshal vs doc samples 2446–2448 / 2460–2464 / 2469–2472
 *       (element order, null omission, no XML declaration);</li>
 *   <li>response JSON vs doc success sample 2539–2600 and invalid sample
 *       2605–2615 — key order = DTO declaration order (legacy has no
 *       {@code @JsonProperty} here), nulls included (legacy ObjectMapper);</li>
 *   <li>XML round-trip: parse → re-marshal → byte-identical body.</li>
 * </ul>
 *
 * <p>A live legacy-capture comparison runs at deploy time (read-only probe,
 * slice-2 procedure).</p>
 */
class TransactionStatusByteCompatTest {

    /** Doc sample 1 — track by TRANS_REF_ID (2446–2448). */
    private static final String DOC_REQ_REF_BODY =
            "<transactionStatusReq><trackType>TRANS_REF_ID</trackType>"
            + "<trackValue>CC013194BAAE00044817</trackValue></transactionStatusReq>";

    /** Doc sample 2 — MOBILE_NO + date range (2460–2464). */
    private static final String DOC_REQ_MOBILE_BODY =
            "<transactionStatusReq><trackType>MOBILE_NO</trackType>"
            + "<trackValue>9876543210</trackValue>"
            + "<fromDate>2016-09-02</fromDate><toDate>2016-09-06</toDate>"
            + "</transactionStatusReq>";

    /** Doc sample 3 — REQUEST_ID (2469–2471). */
    private static final String DOC_REQ_REQID_BODY =
            "<transactionStatusReq><trackType>REQUEST_ID</trackType>"
            + "<trackValue>LIVERT02000012345678421913923201515</trackValue>"
            + "</transactionStatusReq>";

    /** Doc success response body (2540–2600, declaration stripped). */
    private static final String DOC_SUCCESS_BODY =
            "<transactionStatusResp><responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason><txnList>"
            + "<agentId>CC01CC01513515340681</agentId><amount>100000</amount>"
            + "<billerId>OTME00005XXZ43</billerId>"
            + "<txnDate>2023-07-13T17:48:33+05:48</txnDate>"
            + "<txnReferenceId>CC013194BAAE00044817</txnReferenceId>"
            + "<txnStatus>SUCCESS</txnStatus><mobile>9898990084</mobile>"
            + "<approvalRefNumber>12345037</approvalRefNumber>"
            + "<inputParams><paramName>a</paramName><paramValue>10</paramValue></inputParams>"
            + "<inputParams><paramName>a b</paramName><paramValue>20</paramValue></inputParams>"
            + "<inputParams><paramName>a b c</paramName><paramValue>30</paramValue></inputParams>"
            + "<inputParams><paramName>a b c d</paramName><paramValue>40</paramValue></inputParams>"
            + "<inputParams><paramName>a b c d e</paramName><paramValue>50</paramValue></inputParams>"
            + "<txnRespType>FORWARD TYPE RESPONSE</txnRespType><custConvFee>0</custConvFee>"
            + "<respBillNumber>12303</respBillNumber><respBillPeriod>june</respBillPeriod>"
            + "<respCustomerName>BBPS</respCustomerName><respDueDate>2015-06-20</respDueDate>"
            + "</txnList></transactionStatusResp>";

    /** Doc invalid response body (2606–2615, declaration stripped). */
    private static final String DOC_ERROR_BODY =
            "<transactionStatusResp><responseCode>205</responseCode>"
            + "<responseReason>FAILURE</responseReason><errorInfo><error>"
            + "<errorCode>V4008</errorCode>"
            + "<errorMessage>No Txn ID mapped against REQUEST_ID</errorMessage>"
            + "</error></errorInfo></transactionStatusResp>";

    /** Doc success JSON shape (2656–2696 structure, legacy field names). */
    private static final String EXPECTED_SUCCESS_JSON =
            "{\"responseCode\":\"000\",\"responseReason\":\"SUCCESS\",\"txnList\":["
            + "{\"agentId\":\"CC01CC01513515340681\",\"amount\":\"100000\","
            + "\"billerId\":\"OTME00005XXZ43\",\"txnDate\":\"2023-07-13T17:48:33+05:48\","
            + "\"txnReferenceId\":\"CC013194BAAE00044817\",\"txnStatus\":\"SUCCESS\","
            + "\"mobile\":\"9898990084\",\"approvalRefNumber\":\"12345037\","
            + "\"inputParams\":[{\"paramName\":\"a\",\"paramValue\":\"10\"},"
            + "{\"paramName\":\"a b\",\"paramValue\":\"20\"},"
            + "{\"paramName\":\"a b c\",\"paramValue\":\"30\"},"
            + "{\"paramName\":\"a b c d\",\"paramValue\":\"40\"},"
            + "{\"paramName\":\"a b c d e\",\"paramValue\":\"50\"}],"
            + "\"txnRespType\":\"FORWARD TYPE RESPONSE\",\"custConvFee\":\"0\","
            + "\"respBillNumber\":\"12303\",\"respBillPeriod\":\"june\","
            + "\"respCustomerName\":\"BBPS\",\"respDueDate\":\"2015-06-20\"}],"
            + "\"errorInfo\":null}";

    private static final String EXPECTED_ERROR_JSON =
            "{\"responseCode\":\"205\",\"responseReason\":\"FAILURE\",\"txnList\":null,"
            + "\"errorInfo\":{\"error\":[{\"errorCode\":\"V4008\","
            + "\"errorMessage\":\"No Txn ID mapped against REQUEST_ID\"}]}}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String marshalRequest(final TransactionStatusRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(TransactionStatusRequest.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
            final StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);
            return writer.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private TransactionStatusResponse parseResponse(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(TransactionStatusResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            return (TransactionStatusResponse) unmarshaller.unmarshal(new StringReader(xml));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String marshalResponse(final TransactionStatusResponse response) {
        try {
            final JAXBContext context = JAXBContext.newInstance(TransactionStatusResponse.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
            final StringWriter writer = new StringWriter();
            marshaller.marshal(response, writer);
            return writer.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private TransactionStatusRequest request(final String type, final String value) {
        final TransactionStatusRequest request = new TransactionStatusRequest();
        request.setTrackType(type);
        request.setTrackValue(value);
        return request;
    }

    // --- request marshal vs doc samples ----------------------------------------

    @Test
    void requestMarshal_docSampleRefId_byteExact() {
        assertEquals(DOC_REQ_REF_BODY,
                marshalRequest(request("TRANS_REF_ID", "CC013194BAAE00044817")));
    }

    @Test
    void requestMarshal_docSampleMobileWithDates_byteExact() {
        final TransactionStatusRequest req = request("MOBILE_NO", "9876543210");
        req.setFromDate("2016-09-02");
        req.setToDate("2016-09-06");
        assertEquals(DOC_REQ_MOBILE_BODY, marshalRequest(req));
    }

    @Test
    void requestMarshal_docSampleRequestId_byteExact() {
        assertEquals(DOC_REQ_REQID_BODY,
                marshalRequest(request("REQUEST_ID",
                        "LIVERT02000012345678421913923201515")));
    }

    // --- response JSON vs doc samples ------------------------------------------

    @Test
    void successResponse_json_byteExact_declarationOrder() throws Exception {
        final TransactionStatusResponse response = parseResponse(DOC_SUCCESS_BODY);
        assertEquals(EXPECTED_SUCCESS_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void errorResponse_json_byteExact_declarationOrder() throws Exception {
        final TransactionStatusResponse response = parseResponse(DOC_ERROR_BODY);
        assertEquals(EXPECTED_ERROR_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void successEnvelope_json_byteExact() throws Exception {
        final TransactionStatusResponse response = parseResponse(DOC_SUCCESS_BODY);
        final ApiResponse<TransactionStatusResponse> envelope =
                ApiResponse.success("Transaction status retrieved successfully", response);
        final String json = objectMapper.writeValueAsString(envelope);
        assertEquals("{\"success\":true,"
                + "\"message\":\"Transaction status retrieved successfully\","
                + "\"data\":" + EXPECTED_SUCCESS_JSON + ",\"error\":null}", json);
    }

    // --- XML round-trip --------------------------------------------------------

    @Test
    void successResponse_roundTripXml_byteExact() {
        final TransactionStatusResponse response = parseResponse(DOC_SUCCESS_BODY);
        // re-marshal must reproduce the doc body exactly (element order =
        // legacy DTO declaration order; JAXB omits nothing here — all set)
        assertEquals(DOC_SUCCESS_BODY, marshalResponse(response));
    }

    @Test
    void errorResponse_roundTripXml_byteExact() {
        final TransactionStatusResponse response = parseResponse(DOC_ERROR_BODY);
        assertEquals(DOC_ERROR_BODY, marshalResponse(response));
    }

    @Test
    void successResponse_txnListIsRepeatedElementContract() {
        final TransactionStatusResponse response = parseResponse(DOC_SUCCESS_BODY);
        // doc: one <txnList> per transaction (2543–2599); DTO keeps a List
        assertEquals(1, response.getTxnList().size());
        final List<TransactionStatusResponse.InputParam> params =
                response.getTxnList().get(0).getInputParams();
        assertEquals(5, params.size());
        assertEquals("a", params.get(0).getParamName());
        assertEquals("50", params.get(4).getParamValue());
    }
}
