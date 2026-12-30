package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.DepositEnquiryRequest;
import com.billavenue.bbps.dto.DepositEnquiryResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Byte-compat pins for the new Deposit Enquiry route against the
 * <b>document</b> samples — BBPS v2.8.5 3766–3926 is the sole coding
 * reference (no legacy implementation exists):
 *
 * <ul>
 *   <li>request marshal byte-exact vs doc sample 3777–3786 (declaration
 *       stripped) — element order, wrapper, no XML declaration;</li>
 *   <li>request JSON sample (3911–3918) deserializes into the DTO — pins
 *       the flat {@code agents} array contract;</li>
 *   <li>response JSON byte-exact vs doc XML samples 3863–3887 / 3896–3905
 *       parsed then serialized in declaration order (nulls included);</li>
 *   <li>two pinned <b>doc gaps</b>: the doc's JSON response sample
 *       (3920–3926) omits {@code responseCode} though the XML sample has it
 *       (our JSON carries it), and the negative sample's
 *       {@code <ErrorMessage>}</code> tag pair is unparseable as printed
 *       (lowercase mapped);</li>
 *   <li>envelope byte pins for the new route's success/error contracts.</li>
 * </ul>
 *
 * <p>A live read-only probe runs at deploy time (the CU answers with the
 * real ledger/AE001 for the staging institute).</p>
 */
class DepositEnquiryByteCompatTest {

    /** Doc request sample (3777–3786), declaration stripped. */
    private static final String DOC_REQ =
            "<depositDetailsRequest>"
            + "<fromDate>2017-07-10</fromDate>"
            + "<toDate>2017-07-15</toDate>"
            + "<transType>DR</transType>"
            + "<agents>"
            + "<agentId>OU21AB11AGT000008032</agentId>"
            + "<agentId>OU21AB11AGT000008034</agentId>"
            + "<agentId>OU21AB11AGT000008036</agentId>"
            + "</agents>"
            + "</depositDetailsRequest>";

    /** Doc success response (3863–3887), declaration stripped. */
    private static final String DOC_SUCCESS_XML =
            "<DepositEnquiryResponse>"
            + "<responseCode>000</responseCode>"
            + "<instituteId>OU21</instituteId>"
            + "<currentBalance>252000.00</currentBalance>"
            + "<currency>INR</currency>"
            + "<transaction>"
            + "<entry>"
            + "<agentId>OU21AB11AGT000008032</agentId>"
            + "<transactionId>OU212K110400</transactionId>"
            + "<requestId>REF001TRANS0001DT11042017SR00012001</requestId>"
            + "<amount>1160.00</amount>"
            + "<transType>DR</transType>"
            + "<datetime>2017-04-12 12:35:30</datetime>"
            + "</entry>"
            + "<entry>"
            + "<agentId>OU21AB11AGT000008034</agentId>"
            + "<transactionId>OU212K557801</transactionId>"
            + "<requestId>REF001TRANS0001DT11042017SR00095421</requestId>"
            + "<amount>1000.00</amount>"
            + "<transType>DR</transType>"
            + "<datetime>2017-04-11 12:35:30</datetime>"
            + "</entry>"
            + "</transaction>"
            + "</DepositEnquiryResponse>";

    /**
     * Doc failure response (3896–3905) with the tag case corrected — the doc
     * prints {@code <ErrorMessage>…</errorMessage>} (unparseable as-is, gap
     * reported); lowercase matches every other BillAvenue error block.
     */
    private static final String DOC_FAILURE_XML =
            "<DepositEnquiryResponse>"
            + "<responseCode>200</responseCode>"
            + "<errorInfo><error>"
            + "<errorCode>AE001</errorCode>"
            + "<errorMessage>Processing error - Invalid Data. </errorMessage>"
            + "</error></errorInfo>"
            + "</DepositEnquiryResponse>";

    /** Declaration order — success, incl. the empty-list transaction. */
    private static final String EXPECTED_SUCCESS_JSON =
            "{\"responseCode\":\"000\",\"instituteId\":\"OU21\","
            + "\"currentBalance\":\"252000.00\",\"currency\":\"INR\","
            + "\"transaction\":["
            + "{\"agentId\":\"OU21AB11AGT000008032\","
            + "\"transactionId\":\"OU212K110400\","
            + "\"requestId\":\"REF001TRANS0001DT11042017SR00012001\","
            + "\"amount\":\"1160.00\",\"transType\":\"DR\","
            + "\"datetime\":\"2017-04-12 12:35:30\"},"
            + "{\"agentId\":\"OU21AB11AGT000008034\","
            + "\"transactionId\":\"OU212K557801\","
            + "\"requestId\":\"REF001TRANS0001DT11042017SR00095421\","
            + "\"amount\":\"1000.00\",\"transType\":\"DR\","
            + "\"datetime\":\"2017-04-11 12:35:30\"}],"
            + "\"errorInfo\":null}";

    private static final String EXPECTED_FAILURE_JSON =
            "{\"responseCode\":\"200\",\"instituteId\":null,"
            + "\"currentBalance\":null,\"currency\":null,\"transaction\":null,"
            + "\"errorInfo\":{\"error\":[{\"errorCode\":\"AE001\","
            + "\"errorMessage\":\"Processing error - Invalid Data. \"}]}}";

    /** Doc JSON request sample (3911–3918) — flat agents array. */
    private static final String DOC_JSON_REQUEST =
            "{\"fromDate\":\"2024-04-01\",\"toDate\":\"2024-04-01\","
            + "\"transType\":\"\",\"agents\":[],"
            + "\"transactionId\":\"\",\"requestId\":\"\"}";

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

    // --- request pins ----------------------------------------------------------

    @Test
    void request_docSample_byteExact() {
        final DepositEnquiryRequest request = new DepositEnquiryRequest();
        request.setFromDate("2017-07-10");
        request.setToDate("2017-07-15");
        request.setTransType("DR");
        request.setAgents(java.util.List.of(
                "OU21AB11AGT000008032",
                "OU21AB11AGT000008034",
                "OU21AB11AGT000008036"));

        assertEquals(DOC_REQ, marshal(request, DepositEnquiryRequest.class));
    }

    @Test
    void request_jsonSample_deserializes() throws Exception {
        final DepositEnquiryRequest request = objectMapper.readValue(
                DOC_JSON_REQUEST, DepositEnquiryRequest.class);

        assertEquals("2024-04-01", request.getFromDate());
        assertEquals("2024-04-01", request.getToDate());
        assertEquals("", request.getTransType());
        assertEquals(java.util.List.of(), request.getAgents());
        assertEquals("", request.getTransactionId());
        assertEquals("", request.getRequestId());
    }

    // --- response pins ---------------------------------------------------------

    @Test
    void successResponse_json_byteExact_declarationOrder() throws Exception {
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_SUCCESS_XML, DepositEnquiryResponse.class);

        assertEquals(EXPECTED_SUCCESS_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void failureResponse_json_byteExact_declarationOrder() throws Exception {
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_FAILURE_XML, DepositEnquiryResponse.class);

        assertEquals(EXPECTED_FAILURE_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void successResponse_roundTripXml_byteExact() {
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_SUCCESS_XML, DepositEnquiryResponse.class);

        // doc order == declaration order → byte-exact re-marshal
        assertEquals(DOC_SUCCESS_XML, marshal(response, DepositEnquiryResponse.class));
    }

    // --- pinned doc gaps -------------------------------------------------------

    @Test
    void responseJson_carriesResponseCode_docJsonSampleOmitsIt_gap() throws Exception {
        // Doc XML sample (3865) has responseCode; the doc JSON sample
        // (3920–3926) drops it. Our JSON follows the XML contract → gap.
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_SUCCESS_XML, DepositEnquiryResponse.class);

        final String json = objectMapper.writeValueAsString(response);
        assertEquals(true, json.startsWith("{\"responseCode\":\"000\","), json);
    }

    @Test
    void errorMessage_lowercased_docOpensWithCapital_gap() throws Exception {
        // Doc 3902: <ErrorMessage>…</errorMessage> — mismatched case is
        // literally unparseable XML; we map lowercase errorMessage (the
        // convention of every other BillAvenue error block).
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_FAILURE_XML, DepositEnquiryResponse.class);

        final String json = objectMapper.writeValueAsString(response);
        assertEquals(true, json.contains(
                "\"errorMessage\":\"Processing error - Invalid Data. \""), json);
        assertEquals(true, !json.contains("ErrorMessage"), json);
    }

    // --- envelope pins ---------------------------------------------------------

    @Test
    void successEnvelope_json_byteExact() throws Exception {
        final DepositEnquiryResponse response = (DepositEnquiryResponse)
                parse(DOC_SUCCESS_XML, DepositEnquiryResponse.class);
        final ApiResponse<DepositEnquiryResponse> envelope =
                ApiResponse.success("Deposit details retrieved successfully", response);

        assertEquals("{\"success\":true,"
                + "\"message\":\"Deposit details retrieved successfully\","
                + "\"data\":" + EXPECTED_SUCCESS_JSON + ",\"error\":null}",
                objectMapper.writeValueAsString(envelope));
    }

    @Test
    void errorEnvelope_messageEqualsError_byteExact() throws Exception {
        final ApiResponse<Object> envelope = ApiResponse.error(
                "Failed to fetch deposit details: Empty response received");

        assertEquals("{\"success\":false,"
                + "\"message\":\"Failed to fetch deposit details: Empty response received\","
                + "\"data\":null,"
                + "\"error\":\"Failed to fetch deposit details: Empty response received\"}",
                objectMapper.writeValueAsString(envelope));
    }
}
