package com.billavenue.bbps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.service.EncryptionService;
import com.billavenue.bbps.service.RequestIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Slice 3 byte-compat acceptance: for each captured legacy probe (the live
 * legacy service answering real BillAvenue CU errors), our pipeline
 * (mocked-upstream hex → decrypt → JAXB parse → Jackson serialize → envelope)
 * must produce a body <b>byte-identical</b> to the legacy HTTP response.
 *
 * <p>Fixtures (captured 2026-12-27 from the live legacy container; synthetic
 * probe payloads only — no real consumer PII):</p>
 * <ul>
 *   <li>{@code compat/legacy-fetch-&lt;CODE&gt;.xml} — the CU's decrypted
 *       response XML from the legacy log;</li>
 *   <li>{@code compat/legacy-fetch-&lt;CODE&gt;.json} — the legacy HTTP body
 *       for the same probe.</li>
 * </ul>
 *
 * <p>The requestId is regenerated per call, so the stub generator replays the
 * exact id captured in each legacy body — everything else must match byte for
 * byte. All fetches are anonymous → no audit row is written (also asserted).
 * Zero real BillAvenue calls are made (upstream mocked).</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillFetchByteCompatTest {

    private static final String BILL_FETCH_URL = "/api/v1/billavenue/bill-fetch";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EncryptionService encryptionService;

    @Autowired
    private BillAvenueConfig config;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private RestTemplate restTemplate;

    @MockBean
    private RequestIdGenerator requestIdGenerator;

    private static String fixture(final String name) {
        try (InputStream in = BillFetchByteCompatTest.class
                .getResourceAsStream("/compat/" + name)) {
            if (in == null) {
                throw new IllegalStateException("fixture missing: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("fixture unreadable: " + name, e);
        }
    }

    private void upstreamReturns(final String decryptedXml) {
        String hex = encryptionService.encrypt(decryptedXml,
                config.getWorkingKey(), config.getIv());
        when(restTemplate.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(hex));
    }

    private void replayRequestIdFrom(final String expectedJson) throws IOException {
        String requestId = new ObjectMapper().readTree(expectedJson)
                .path("data").path("requestId").asText();
        when(requestIdGenerator.generate()).thenReturn(requestId);
    }

    private String performPost(final String requestBody) throws Exception {
        return mockMvc.perform(post(BILL_FETCH_URL)
                        .contentType("application/json")
                        .content(requestBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private void assertByteIdentical(final String code, final String requestBody)
            throws Exception {
        String expected = fixture("legacy-fetch-" + code + ".json");
        upstreamReturns(fixture("legacy-fetch-" + code + ".xml"));
        replayRequestIdFrom(expected);

        String actual = performPost(requestBody);

        assertEquals(expected, actual,
                code + " body must be byte-identical to the live legacy response");
    }

    // --- The seven captured probe pairs ----------------------------------------

    @Test
    void bfr001_badCustomerAccount_isByteIdentical() throws Exception {
        assertByteIdentical("BFR001",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"customerInfo\":{\"customerMobile\":\"9892506507\"},"
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                        + "\"paramValue\":\"12345\"}]}}");
    }

    @Test
    void e001_emptyMobile_isByteIdentical() throws Exception {
        assertByteIdentical("E001",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"customerInfo\":{\"customerMobile\":\"\"},"
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                        + "\"paramValue\":\"12345\"}]}}");
    }

    @Test
    void e002_nineDigitMobile_isByteIdentical() throws Exception {
        assertByteIdentical("E002",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"customerInfo\":{\"customerMobile\":\"989250650\"},"
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                        + "\"paramValue\":\"12345\"}]}}");
    }

    @Test
    void e011_shortBillerId_isByteIdentical() throws Exception {
        assertByteIdentical("E011",
                "{\"billerId\":\"SHORT\","
                        + "\"customerInfo\":{\"customerMobile\":\"9892506507\"},"
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                        + "\"paramValue\":\"12345\"}]}}");
    }

    @Test
    void um001_missingCustomerInfo_isByteIdentical() throws Exception {
        // Legacy never crashes on a missing customerInfo — JAXB omits the
        // element and the CU answers UM001 (verified live 2026-12-27).
        assertByteIdentical("UM001",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"CustomerId\","
                        + "\"paramValue\":\"12345\"}]}}");
    }

    @Test
    void e136_missingInputParams_isByteIdentical() throws Exception {
        assertByteIdentical("E136",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"customerInfo\":{\"customerMobile\":\"9892506507\"}}");
    }

    @Test
    void e133_unknownBiller_isByteIdentical() throws Exception {
        assertByteIdentical("E133",
                "{\"billerId\":\"POCK00000NATDZ\","
                        + "\"customerInfo\":{\"customerMobile\":\"8004480444\"},"
                        + "\"inputParams\":{\"input\":[{\"paramName\":\"MOBILE NUMBER\","
                        + "\"paramValue\":\"8004480444\"}]}}");
    }

    // --- Audit table must stay untouched (anonymous fetches) --------------------

    @Test
    void anonymousFetch_writesNoAuditRow() throws Exception {
        Integer before = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_fetch", Integer.class);

        assertByteIdentical("E136",
                "{\"billerId\":\"DELECTRICITY01\","
                        + "\"customerInfo\":{\"customerMobile\":\"9892506507\"}}");

        Integer after = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bill_fetch", Integer.class);
        assertEquals(before, after,
                "anonymous fetches must not write bill_fetch rows (legacy behavior)");
        assertEquals(0, after, "fresh test DB starts empty");
    }
}
