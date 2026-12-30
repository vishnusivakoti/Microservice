package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.dto.ComplaintRegistrationRequest;
import com.billavenue.bbps.dto.ComplaintRegistrationResponse;
import com.billavenue.bbps.dto.ComplaintTrackingRequest;
import com.billavenue.bbps.dto.ComplaintTrackingResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Byte-compat pins for Complaints (slice 5) against the <b>document</b>
 * samples — BBPS v2.8.5 is the sole coding reference:
 *
 * <ul>
 *   <li>request marshal vs doc samples 2722–2726 (register) and 2901–2903
 *       (track) — element order, null omission, no XML declaration;</li>
 *   <li>response JSON vs doc samples 2836–2842 (register, incl. the dropped
 *       {@code <transactionDetails/>}) and 2907–2913 (track) — key order =
 *       DTO declaration order (legacy has no {@code @JsonProperty}), nulls
 *       included (legacy ObjectMapper);</li>
 *   <li>XML round-trip: parse → re-marshal → byte-identical body.</li>
 * </ul>
 *
 * <p>A live legacy-capture comparison runs at deploy time (probe: register
 * with an invalid txnRefId → CU validation error, <b>no complaint created</b>;
 * track with a bogus id — read-only).</p>
 */
class ComplaintByteCompatTest {

    /** Doc register request sample (2722–2726) — body, declaration stripped. */
    private static final String DOC_REGISTER_REQ_BODY =
            "<complaintRegistrationReq>"
            + "<txnRefId>CC015135BAAA92192259</txnRefId>"
            + "<complaintDesc>Complaint initiated through API</complaintDesc>"
            + "<complaintDisposition>Bill Paid but Amount not adjusted or still showing due amount "
            + "</complaintDisposition></complaintRegistrationReq>";

    /** Doc track request sample (2901–2903). */
    private static final String DOC_TRACK_REQ_BODY =
            "<complaintTrackingReq><complaintId>CC01FDB0334EB11</complaintId>"
            + "</complaintTrackingReq>";

    /** Doc register response sample (2836–2842) — body, declaration stripped. */
    private static final String DOC_REGISTER_RESP_BODY =
            "<complaintRegistrationResp>"
            + "<complaintAssigned>OU12</complaintAssigned>"
            + "<complaintId>CC01FDB0334EB11</complaintId>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason>"
            + "<transactionDetails/></complaintRegistrationResp>";

    /** Doc track response sample (2907–2913) — body, declaration stripped. */
    private static final String DOC_TRACK_RESP_BODY =
            "<complaintTrackingResp>"
            + "<complaintId>CC01FDB0334EB11</complaintId>"
            + "<complaintRemarks>NA</complaintRemarks>"
            + "<responseCode>000</responseCode>"
            + "<responseReason>SUCCESS</responseReason>"
            + "<complaintStatus>ASSIGNED</complaintStatus>"
            + "</complaintTrackingResp>";

    /**
     * Doc register response as legacy serializes it: declaration order minus
     * the doc-only {@code transactionDetails} (legacy has no such field).
     */
    private static final String EXPECTED_REGISTER_JSON =
            "{\"complaintAssigned\":\"OU12\",\"complaintId\":\"CC01FDB0334EB11\","
            + "\"responseCode\":\"000\",\"responseReason\":\"SUCCESS\",\"errorInfo\":null}";

    private static final String EXPECTED_TRACK_JSON =
            "{\"complaintAssigned\":null,\"complaintId\":\"CC01FDB0334EB11\","
            + "\"complaintRemarks\":\"NA\",\"responseCode\":\"000\","
            + "\"responseReason\":\"SUCCESS\",\"complaintStatus\":\"ASSIGNED\","
            + "\"errorInfo\":null}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String marshal(final Object request, final Class<?> clazz) {
        try {
            final JAXBContext context = JAXBContext.newInstance(clazz);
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
    void registerRequest_docSample_byteExact() {
        final ComplaintRegistrationRequest request = new ComplaintRegistrationRequest();
        request.setTxnRefId("CC015135BAAA92192259");
        request.setComplaintDesc("Complaint initiated through API");
        request.setComplaintDisposition(
                "Bill Paid but Amount not adjusted or still showing due amount ");

        assertEquals(DOC_REGISTER_REQ_BODY,
                marshal(request, ComplaintRegistrationRequest.class));
    }

    @Test
    void trackRequest_docSample_byteExact() {
        final ComplaintTrackingRequest request = new ComplaintTrackingRequest();
        request.setComplaintId("CC01FDB0334EB11");

        assertEquals(DOC_TRACK_REQ_BODY, marshal(request, ComplaintTrackingRequest.class));
    }

    // --- response JSON vs doc samples ------------------------------------------

    @Test
    void registerResponse_json_byteExact_declarationOrder() throws Exception {
        final ComplaintRegistrationResponse response = (ComplaintRegistrationResponse)
                parse(DOC_REGISTER_RESP_BODY, ComplaintRegistrationResponse.class);
        // <transactionDetails/> dropped by JAXB (no legacy field) → absent in JSON
        assertEquals(EXPECTED_REGISTER_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void trackResponse_json_byteExact_declarationOrder() throws Exception {
        final ComplaintTrackingResponse response = (ComplaintTrackingResponse)
                parse(DOC_TRACK_RESP_BODY, ComplaintTrackingResponse.class);
        assertEquals(EXPECTED_TRACK_JSON, objectMapper.writeValueAsString(response));
    }

    @Test
    void registerEnvelope_json_byteExact() throws Exception {
        final ComplaintRegistrationResponse response = (ComplaintRegistrationResponse)
                parse(DOC_REGISTER_RESP_BODY, ComplaintRegistrationResponse.class);
        final ApiResponse<ComplaintRegistrationResponse> envelope =
                ApiResponse.success("Complaint registered successfully", response);
        assertEquals("{\"success\":true,"
                + "\"message\":\"Complaint registered successfully\","
                + "\"data\":" + EXPECTED_REGISTER_JSON + ",\"error\":null}",
                objectMapper.writeValueAsString(envelope));
    }

    @Test
    void trackEnvelope_json_byteExact() throws Exception {
        final ComplaintTrackingResponse response = (ComplaintTrackingResponse)
                parse(DOC_TRACK_RESP_BODY, ComplaintTrackingResponse.class);
        final ApiResponse<ComplaintTrackingResponse> envelope =
                ApiResponse.success("Complaint status retrieved successfully", response);
        assertEquals("{\"success\":true,"
                + "\"message\":\"Complaint status retrieved successfully\","
                + "\"data\":" + EXPECTED_TRACK_JSON + ",\"error\":null}",
                objectMapper.writeValueAsString(envelope));
    }

    // --- XML round-trip --------------------------------------------------------

    @Test
    void registerResponse_roundTripXml_byteExact() {
        final ComplaintRegistrationResponse response = (ComplaintRegistrationResponse)
                parse(DOC_REGISTER_RESP_BODY, ComplaintRegistrationResponse.class);
        // re-marshal omits transactionDetails (no legacy field) — everything
        // else reproduces the doc body byte-for-byte
        assertEquals(DOC_REGISTER_RESP_BODY.replace("<transactionDetails/>", ""),
                marshal(response, ComplaintRegistrationResponse.class));
    }

    @Test
    void trackResponse_roundTripXml_byteExact() {
        final ComplaintTrackingResponse response = (ComplaintTrackingResponse)
                parse(DOC_TRACK_RESP_BODY, ComplaintTrackingResponse.class);
        assertEquals(DOC_TRACK_RESP_BODY, marshal(response, ComplaintTrackingResponse.class));
    }
}
