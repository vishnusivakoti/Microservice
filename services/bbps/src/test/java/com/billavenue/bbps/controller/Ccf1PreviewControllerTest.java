package com.billavenue.bbps.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.billavenue.bbps.dto.Ccf1PreviewRequest;
import com.billavenue.bbps.dto.Ccf1PreviewResponse;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.service.Ccf1PreviewService;

/**
 * MockMvc contract tests for the <b>additive</b> {@code POST
 * /api/v1/billavenue/ccf1-preview} route (audit §8, user-approved
 * 2026-12-29): standard 400 contract (no legacy quirk on a new route),
 * envelope/message pins and JSON body → DTO mapping.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Ccf1PreviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private Ccf1PreviewService ccf1PreviewService;

    private Ccf1PreviewResponse mandatoryResponse() {
        final Ccf1PreviewResponse response = new Ccf1PreviewResponse();
        response.setBillerId("PREP00000NAT8K");
        response.setBillerCategory("Prepaid Meter");
        response.setCcf1Mandatory(true);
        response.setAmount(15000L);
        response.setFlatFee("500");
        response.setPercentFee("0.0");
        response.setFeeSource("MDM");
        response.setCcf1("590");
        response.setTotalAmount(15590L);
        return response;
    }

    private String body() {
        return "{\"billerId\":\"PREP00000NAT8K\",\"amount\":15000}";
    }

    @Test
    void post_200_exactEnvelope() throws Exception {
        when(ccf1PreviewService.preview(any())).thenReturn(mandatoryResponse());

        mockMvc.perform(post("/api/v1/billavenue/ccf1-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message")
                        .value("CCF1 preview generated successfully"))
                .andExpect(jsonPath("$.data.billerId").value("PREP00000NAT8K"))
                .andExpect(jsonPath("$.data.billerCategory").value("Prepaid Meter"))
                .andExpect(jsonPath("$.data.ccf1Mandatory").value(true))
                .andExpect(jsonPath("$.data.amount").value(15000))
                .andExpect(jsonPath("$.data.flatFee").value("500"))
                .andExpect(jsonPath("$.data.percentFee").value("0.0"))
                .andExpect(jsonPath("$.data.feeSource").value("MDM"))
                .andExpect(jsonPath("$.data.ccf1").value("590"))
                .andExpect(jsonPath("$.data.totalAmount").value(15590))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void post_invalidInput_isHTTP400_messageEqualsError() throws Exception {
        when(ccf1PreviewService.preview(any()))
                .thenThrow(new BillAvenueException("amount must be a positive number (paise)"));

        mockMvc.perform(post("/api/v1/billavenue/ccf1-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message",
                        containsString("amount must be a positive number")))
                .andExpect(jsonPath("$.error",
                        containsString("amount must be a positive number")))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void post_bodyMappedToService() throws Exception {
        when(ccf1PreviewService.preview(any())).thenReturn(mandatoryResponse());

        mockMvc.perform(post("/api/v1/billavenue/ccf1-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerId\":\"DELECTRICITY01\",\"amount\":7070000}"))
                .andExpect(status().isOk());

        final ArgumentCaptor<Ccf1PreviewRequest> captor =
                ArgumentCaptor.forClass(Ccf1PreviewRequest.class);
        verify(ccf1PreviewService).preview(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "DELECTRICITY01", captor.getValue().getBillerId());
        org.junit.jupiter.api.Assertions.assertEquals(
                7070000L, captor.getValue().getAmount());
    }

    @Test
    void post_neverCalled_whenMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/billavenue/ccf1-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("Validation failed: malformed request body"));
        verify(ccf1PreviewService, never()).preview(any());
    }
}
