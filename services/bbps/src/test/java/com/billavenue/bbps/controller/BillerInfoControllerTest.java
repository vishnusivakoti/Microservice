package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.dto.BillerCategoryResponse;
import com.billavenue.bbps.dto.BillerDetail;
import com.billavenue.bbps.dto.BillerInfoResponse;
import com.billavenue.bbps.dto.BillerSummary;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.BillerInfoService;

/**
 * MockMvc contract tests for the seven {@code /api/v1/billavenue} biller-info
 * routes — envelope/message byte-compat pins, path-validation 400s, the
 * single-arg DELETE quirk, route precedence of literal {@code /all} and
 * {@code /delete-all} over {@code {billerId}}, and the configured test biller id.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillerInfoControllerTest {

    private static final String BILLER_ID = "OTME00005XXZ43";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BillerInfoService billerInfoService;

    private BillerInfoResponse okResponse() {
        BillerInfoResponse response = new BillerInfoResponse();
        response.setResponseCode("000");
        BillerInfoResponse.Biller biller = new BillerInfoResponse.Biller();
        biller.setBillerId(BILLER_ID);
        biller.setBillerName("AIRTEL");
        biller.setBillerCategory("Mobile Prepaid");
        response.setBiller(List.of(biller));
        return response;
    }

    // --- GET /biller-info/{billerId} ----------------------------------------

    @Test
    void getBillerInfo_200_exactEnvelope() throws Exception {
        when(billerInfoService.getBillerInfo(BILLER_ID)).thenReturn(okResponse());

        mockMvc.perform(get("/api/v1/billavenue/biller-info/{id}", BILLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Biller information retrieved successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.responseCode").value("000"))
                .andExpect(jsonPath("$.data.biller[0].billerId").value(BILLER_ID))
                .andExpect(jsonPath("$.data.biller[0].billerName").value("AIRTEL"));

        verify(billerInfoService).getBillerInfo(BILLER_ID);
    }

    @Test
    void getBillerInfo_shortId_400PathValidation() throws Exception {
        mockMvc.perform(get("/api/v1/billavenue/biller-info/{id}", "SHORT123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Validation failed")))
                .andExpect(jsonPath("$.message",
                        containsString("Biller ID must be exactly 14 characters")));

        verify(billerInfoService, never()).getBillerInfo("SHORT123");
    }

    @Test
    void getBillerInfo_upstreamError_400ExactMessage() throws Exception {
        when(billerInfoService.getBillerInfo(BILLER_ID))
                .thenThrow(new BillAvenueException(
                        "Failed to fetch biller info: Empty response received from BillAvenue"));

        mockMvc.perform(get("/api/v1/billavenue/biller-info/{id}", BILLER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(
                        "Failed to fetch biller info: Empty response received from BillAvenue"))
                .andExpect(jsonPath("$.error").value(
                        "Failed to fetch biller info: Empty response received from BillAvenue"));
    }

    // --- GET /test/biller-info ----------------------------------------------

    @Test
    void testBillerInfo_usesConfiguredTestBillerId() throws Exception {
        when(billerInfoService.getBillerInfo(BILLER_ID)).thenReturn(okResponse());

        mockMvc.perform(get("/api/v1/billavenue/test/biller-info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Test successful - Biller information retrieved"))
                .andExpect(jsonPath("$.data.responseCode").value("000"));

        // 🔧 approved deviation: id comes from billavenue.test-biller-id config
        verify(billerInfoService).getBillerInfo(BILLER_ID);
    }

    // --- GET /biller-info/all ------------------------------------------------

    @Test
    void getAllBillers_200_exactEnvelopeAndArray() throws Exception {
        BillerSummary summary = new BillerSummary("AAAA00000AAAAA", "BSEB",
                "Electricity", List.of());
        when(billerInfoService.getAllBillers()).thenReturn(List.of(summary));

        mockMvc.perform(get("/api/v1/billavenue/biller-info/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Billers retrieved successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].billerId").value("AAAA00000AAAAA"))
                .andExpect(jsonPath("$.data[0].billerName").value("BSEB"))
                .andExpect(jsonPath("$.data[0].billerCategory").value("Electricity"));
    }

    @Test
    void getAllBillers_literalRouteWinsOverPathVariable() throws Exception {
        // "all" is 3 chars — if the {billerId} route won, this would 400.
        when(billerInfoService.getAllBillers()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/billavenue/biller-info/all"))
                .andExpect(status().isOk());

        verify(billerInfoService, never()).getBillerInfo("all");
        verify(billerInfoService).getAllBillers();
    }

    // --- DELETE routes -------------------------------------------------------

    @Test
    void deleteBiller_200_singleArgSuccessFactoryQuirk() throws Exception {
        mockMvc.perform(delete("/api/v1/billavenue/biller-info/{id}", BILLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                // legacy quirk: single-arg factory -> message "Success",
                // the human text moves to data
                .andExpect(jsonPath("$.message").value("Success"))
                .andExpect(jsonPath("$.data").value("Biller deleted successfully"))
                .andExpect(jsonPath("$.error").value((String) null));

        verify(billerInfoService).deleteBillerById(BILLER_ID);
    }

    @Test
    void deleteBiller_shortId_400PathValidation() throws Exception {
        mockMvc.perform(delete("/api/v1/billavenue/biller-info/{id}", "SHORT123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Validation failed")));

        verify(billerInfoService, never()).deleteBillerById("SHORT123");
    }

    @Test
    void deleteAllBillerInfo_200_singleArgSuccessFactoryQuirk() throws Exception {
        mockMvc.perform(delete("/api/v1/billavenue/biller-info/delete-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Success"))
                .andExpect(jsonPath("$.data")
                        .value("All biller information deleted successfully"));

        verify(billerInfoService).deleteAllBillerInfo();
    }

    @Test
    void deleteAll_literalRouteWinsOverPathVariable() throws Exception {
        // "delete-all" must hit the literal route (delete-all is not 14 chars).
        mockMvc.perform(delete("/api/v1/billavenue/biller-info/delete-all"))
                .andExpect(status().isOk());

        verify(billerInfoService, never()).deleteBillerById("delete-all");
    }

    @Test
    void deleteBiller_unknownId_400ExactMessage() throws Exception {
        org.mockito.Mockito.doThrow(
                        new BillAvenueException("Biller not found with ID: " + BILLER_ID))
                .when(billerInfoService).deleteBillerById(BILLER_ID);

        mockMvc.perform(delete("/api/v1/billavenue/biller-info/{id}", BILLER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Biller not found with ID: " + BILLER_ID));
    }

    // --- POST /biller-info/add ----------------------------------------------

    @Test
    void addBillerInfo_200_exactEnvelope() throws Exception {
        when(billerInfoService.addBillerInfo(BILLER_ID))
                .thenReturn(new BillerSummary(BILLER_ID, "AIRTEL", "Mobile Prepaid"));

        mockMvc.perform(post("/api/v1/billavenue/biller-info/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"" + BILLER_ID + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Biller added successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data.billerId").value(BILLER_ID))
                .andExpect(jsonPath("$.data.billerName").value("AIRTEL"))
                .andExpect(jsonPath("$.data.billerCategory").value("Mobile Prepaid"));

        verify(billerInfoService).addBillerInfo(BILLER_ID);
    }

    @Test
    void addBillerInfo_blankId_400Validation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/biller-info/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"\"}"))
                .andExpect(status().isBadRequest())
                // Approved 🔧 deviation: legacy had no handler at all (500 →
                // catch-all); we return 400. Blank violates BOTH @NotBlank and
                // @Size and Spring's field-error order is unspecified, so only
                // pin the stable parts of the envelope/message.
                .andExpect(jsonPath("$.message", containsString("Validation failed")))
                .andExpect(jsonPath("$.message", containsString("billerId")));

        verify(billerInfoService, never()).addBillerInfo("");
    }

    @Test
    void addBillerInfo_wrongLength_400Validation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/biller-info/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"TOOSHORT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message",
                        containsString("Biller ID must be exactly 14 characters")));
    }

    @Test
    void addBillerInfo_malformedJson_400ApprovedDeviation() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/biller-info/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
    }

    @Test
    void addBillerInfo_duplicate_400ExactMessage() throws Exception {
        when(billerInfoService.addBillerInfo(BILLER_ID))
                .thenThrow(new BillAvenueException("Biller already exists with ID: " + BILLER_ID));

        mockMvc.perform(post("/api/v1/billavenue/biller-info/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"" + BILLER_ID + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Biller already exists with ID: " + BILLER_ID));
    }

    // --- Anonymous access (permitAll — legacy quirk) -------------------------

    @Test
    void allRoutes_allowedWithoutAuthentication() throws Exception {
        when(billerInfoService.getAllBillers()).thenReturn(List.of());

        // No Authorization header anywhere in this test class -> permitAll.
        mockMvc.perform(get("/api/v1/billavenue/biller-info/all"))
                .andExpect(status().isOk());
    }

    // --- additive routes (fix 1/2, user decisions 2026-12-27) -----------------

    @Test
    void getCategories_200_exactEnvelope() throws Exception {
        when(billerInfoService.getCategories())
                .thenReturn(List.of(new BillerCategoryResponse("Electricity"),
                        new BillerCategoryResponse("Mobile Prepaid")));

        mockMvc.perform(get("/api/v1/billavenue/biller-categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Categories retrieved successfully"))
                .andExpect(jsonPath("$.error").value((String) null))
                .andExpect(jsonPath("$.data[0].categoryName").value("Electricity"))
                .andExpect(jsonPath("$.data[1].categoryName").value("Mobile Prepaid"));

        verify(billerInfoService).getCategories();
    }

    @Test
    void getAllBillersFull_200_carriesTheFourFlags() throws Exception {
        final BillerDetail detail = new BillerDetail();
        detail.setBillerId(BILLER_ID);
        detail.setBillerName("AIRTEL");
        detail.setBillerCategory("Mobile Prepaid");
        detail.setBillerAdhoc("true");
        detail.setBillerPaymentExactness("Exact and above");
        detail.setBillerFetchRequiremet("MANDATORY");
        detail.setBillerSupportBillValidation("NOT_SUPPORTED");
        when(billerInfoService.getAllBillersFull()).thenReturn(List.of(detail));

        mockMvc.perform(get("/api/v1/billavenue/biller-info/full"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("Billers retrieved successfully"))
                .andExpect(jsonPath("$.data[0].billerId").value(BILLER_ID))
                .andExpect(jsonPath("$.data[0].billerAdhoc").value("true"))
                .andExpect(jsonPath("$.data[0].billerPaymentExactness")
                        .value("Exact and above"))
                .andExpect(jsonPath("$.data[0].billerFetchRequiremet").value("MANDATORY"))
                .andExpect(jsonPath("$.data[0].billerSupportBillValidation")
                        .value("NOT_SUPPORTED"));

        verify(billerInfoService).getAllBillersFull();
    }

    @Test
    void fullRoute_winsOverPathVariable_noUpstreamLookup() throws Exception {
        // Spring literal-match precedence: /biller-info/full must NOT be
        // treated as billerId="full" (which would fail the 14-char constraint).
        when(billerInfoService.getAllBillersFull()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/billavenue/biller-info/full"))
                .andExpect(status().isOk());

        verify(billerInfoService).getAllBillersFull();
        verify(billerInfoService, never()).getBillerInfo("full");
    }
}
