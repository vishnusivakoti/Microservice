package com.billavenue.bbps.controller;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillFetchRequest;
import com.billavenue.bbps.dto.BillFetchResponse;
import com.billavenue.bbps.service.BillFetchService;

/**
 * Bill Fetch endpoints under {@code /api/v1/billavenue} — routes, messages and
 * quirks byte-compatible with the legacy {@code BillFetchController}:
 *
 * <ul>
 *   <li>{@code POST /bill-fetch} → message {@code "Bill fetched successfully"}
 *       (kept even when the CU answers with an error code — legacy quirk);</li>
 *   <li>{@code GET /test/bill-fetch/{billerId}/{customerId}} → message
 *       {@code "Test successful - Bill fetched"};</li>
 *   <li><b>🔧 F2/F3 fix:</b> the legacy test route hardcoded agentId, device
 *       ip/mac and the customer PII literals (mobile/email/Aadhaar/PAN) in
 *       source — now all six come from {@code billavenue.*} config;</li>
 *   <li>no bean validation anywhere (legacy has none — the CU validates and
 *       answers with document error codes).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class BillFetchController {

    private static final Logger log = LoggerFactory.getLogger(BillFetchController.class);

    private final BillFetchService billFetchService;
    private final BillAvenueConfig config;

    /**
     * @param billFetchService bill fetch business logic
     * @param config           BillAvenue config (test-route literals, device defaults)
     */
    public BillFetchController(final BillFetchService billFetchService,
                               final BillAvenueConfig config) {
        this.billFetchService = billFetchService;
        this.config = config;
    }

    /**
     * Fetches a bill for the given biller/customer payload.
     *
     * @param request fetch request body (no validation — CU enforces)
     * @return 200 {@code ApiResponse<BillFetchResponse>}
     */
    @PostMapping("/bill-fetch")
    public ResponseEntity<ApiResponse<BillFetchResponse>> fetchBill(
            @RequestBody final BillFetchRequest request) {
        log.info("API Request: POST /bill-fetch for billerId: {}", request.getBillerId());

        final BillFetchResponse response = billFetchService.fetchBill(request);

        return ResponseEntity.ok(ApiResponse.success("Bill fetched successfully", response));
    }

    /**
     * Test endpoint with config-driven agent/device/customer literals (legacy
     * hardcoded them in source — 🔧 approved move to config).
     *
     * @param billerId   biller id path variable
     * @param customerId customer account id path variable
     * @return 200 {@code ApiResponse<BillFetchResponse>}
     */
    @GetMapping("/test/bill-fetch/{billerId}/{customerId}")
    public ResponseEntity<ApiResponse<BillFetchResponse>> testBillFetch(
            @PathVariable final String billerId,
            @PathVariable final String customerId) {
        log.info("Test API Request: GET /test/bill-fetch/{}/{}", billerId, customerId);

        final BillFetchRequest request = new BillFetchRequest();
        request.setAgentId(config.getAgentId());
        request.setBillerId(billerId);

        final BillFetchRequest.AgentDeviceInfo deviceInfo =
                new BillFetchRequest.AgentDeviceInfo();
        deviceInfo.setInitChannel("AGT");
        deviceInfo.setIp(config.getDefaultDeviceIp());
        deviceInfo.setMac(config.getDefaultDeviceMac());
        request.setAgentDeviceInfo(deviceInfo);

        final BillFetchRequest.CustomerInfo customerInfo =
                new BillFetchRequest.CustomerInfo();
        customerInfo.setCustomerMobile(config.getTestFetchMobile());
        customerInfo.setCustomerEmail(config.getTestFetchEmail());
        customerInfo.setCustomerAdhaar(config.getTestFetchAdhaar());
        customerInfo.setCustomerPan(config.getTestFetchPan());
        request.setCustomerInfo(customerInfo);

        final BillFetchRequest.InputParams inputParams =
                new BillFetchRequest.InputParams();
        final List<BillFetchRequest.Input> inputs = new ArrayList<>();
        final BillFetchRequest.Input input = new BillFetchRequest.Input();
        input.setParamName("CustomerId");
        input.setParamValue(customerId);
        inputs.add(input);
        inputParams.setInput(inputs);
        request.setInputParams(inputParams);

        final BillFetchResponse response = billFetchService.fetchBill(request);

        return ResponseEntity.ok(ApiResponse.success("Test successful - Bill fetched", response));
    }
}
