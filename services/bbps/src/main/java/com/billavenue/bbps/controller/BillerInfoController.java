package com.billavenue.bbps.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;
import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillerCategoryResponse;
import com.billavenue.bbps.dto.BillerDetail;
import com.billavenue.bbps.dto.BillerInfoResponse;
import com.billavenue.bbps.dto.BillerSummary;
import com.billavenue.bbps.service.BillerInfoService;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Biller Info endpoints under {@code /api/v1/billavenue} — routes, message
 * strings and quirks byte-compatible with the legacy controller:
 *
 * <ul>
 *   <li>{@code GET /biller-info/{billerId}} + {@code DELETE /biller-info/{billerId}}
 *       carry path constraints (class-level {@code @Validated} → 400
 *       {@code "Validation failed: …"} via ConstraintViolationException);</li>
 *   <li>literal routes {@code /biller-info/all} and {@code /biller-info/delete-all}
 *       win over {@code {billerId}} (Spring exact-match rule);</li>
 *   <li>DELETE responses use the <b>single-arg</b> {@code ApiResponse.success}
 *       factory → {@code message:"Success"}, {@code data:"…deleted…"} (legacy
 *       quirk, replicated);</li>
 *   <li>{@code /test/biller-info} biller id moved to config
 *       {@code billavenue.test-biller-id} (🔧 approved).</li>
 * </ul>
 *
 * <p>The {@code /health} route lives in {@link HealthController} (same prefix).</p>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
@Validated
public class BillerInfoController {

    private static final Logger log = LoggerFactory.getLogger(BillerInfoController.class);

    private final BillerInfoService billerInfoService;
    private final BillAvenueConfig config;

    /**
     * @param billerInfoService biller business logic
     * @param config            BillAvenue config (test biller id)
     */
    public BillerInfoController(final BillerInfoService billerInfoService,
                                final BillAvenueConfig config) {
        this.billerInfoService = billerInfoService;
        this.config = config;
    }

    /**
     * Gets biller information (cache first, then upstream MDM).
     *
     * @param billerId 14-char biller id
     * @return 200 {@code ApiResponse<BillerInfoResponse>}
     */
    @GetMapping("/biller-info/{billerId}")
    public ResponseEntity<ApiResponse<BillerInfoResponse>> getBillerInfo(
            @PathVariable
            @NotBlank(message = "Biller ID cannot be blank")
            @Size(min = 14, max = 14, message = "Biller ID must be exactly 14 characters")
            final String billerId) {

        log.info("API Request: GET /biller-info/{}", billerId);

        BillerInfoResponse response = billerInfoService.getBillerInfo(billerId);

        return ResponseEntity.ok(ApiResponse.success(
                "Biller information retrieved successfully",
                response));
    }

    /**
     * Test endpoint with the configured test biller id.
     *
     * @return 200 {@code ApiResponse<BillerInfoResponse>}
     */
    @GetMapping("/test/biller-info")
    public ResponseEntity<ApiResponse<BillerInfoResponse>> testBillerInfo() {
        String testBillerId = config.getTestBillerId();
        log.info("Test API Request: GET /test/biller-info with billerId: {}", testBillerId);

        BillerInfoResponse response = billerInfoService.getBillerInfo(testBillerId);

        return ResponseEntity.ok(ApiResponse.success(
                "Test successful - Biller information retrieved",
                response));
    }

    /**
     * Deletes all cached billers (single-arg success factory — legacy quirk).
     *
     * @return 200 with {@code data:"All biller information deleted successfully"}
     */
    @DeleteMapping("/biller-info/delete-all")
    public ResponseEntity<ApiResponse<String>> deleteAllBillerInfo() {
        log.info("API Request: DELETE /biller-info/delete-all");

        billerInfoService.deleteAllBillerInfo();

        return ResponseEntity.ok(ApiResponse.success(
                "All biller information deleted successfully"));
    }

    /**
     * Deletes one cached biller (single-arg success factory — legacy quirk).
     *
     * @param billerId 14-char biller id
     * @return 200 with {@code data:"Biller deleted successfully"}
     */
    @DeleteMapping("/biller-info/{billerId}")
    public ResponseEntity<ApiResponse<String>> deleteBillerById(
            @PathVariable
            @NotBlank(message = "Biller ID cannot be blank")
            @Size(min = 14, max = 14, message = "Biller ID must be exactly 14 characters")
            final String billerId) {
        log.info("API Request: DELETE /biller-info/{}", billerId);

        billerInfoService.deleteBillerById(billerId);

        return ResponseEntity.ok(ApiResponse.success(
                "Biller deleted successfully"));
    }

    /**
     * Adds a biller by fetching its info from BillAvenue.
     *
     * @param request biller id payload
     * @return 200 {@code ApiResponse<BillerSummary>}
     */
    @PostMapping("/biller-info/add")
    public ResponseEntity<ApiResponse<BillerSummary>> addBillerInfo(
            @RequestBody @Validated final AddBillerRequest request) {
        log.info("API Request: POST /biller-info/add for billerId: {}", request.getBillerId());

        BillerSummary summary = billerInfoService.addBillerInfo(request.getBillerId());

        return ResponseEntity.ok(ApiResponse.success(
                "Biller added successfully",
                summary));
    }

    /**
     * Lists all cached billers.
     *
     * @return 200 {@code ApiResponse<List<BillerSummary>>}
     */
    @GetMapping("/biller-info/all")
    public ResponseEntity<ApiResponse<List<BillerSummary>>> getAllBillers() {
        log.info("API Request: GET /biller-info/all");

        List<BillerSummary> billers = billerInfoService.getAllBillers();

        return ResponseEntity.ok(ApiResponse.success(
                "Billers retrieved successfully",
                billers));
    }

    /**
     * Lists the bill-category reference rows (additive route — user decision
     * 2026-12-27, legacy has no categories endpoint). Literal {@code /biller-categories}
     * does not collide with {@code /biller-info/{billerId}}.
     *
     * @return 200 {@code ApiResponse<List<BillerCategoryResponse>>} in display order
     */
    @GetMapping("/biller-categories")
    public ResponseEntity<ApiResponse<List<BillerCategoryResponse>>> getCategories() {
        log.info("API Request: GET /biller-categories");

        List<BillerCategoryResponse> categories = billerInfoService.getCategories();

        return ResponseEntity.ok(ApiResponse.success(
                "Categories retrieved successfully",
                categories));
    }

    /**
     * Lists all cached billers <b>plus the four MDM behavior flags</b> the
     * frontend needs (additive route — user decision 2026-12-27). The literal
     * {@code full} wins over {@code {billerId}} by Spring's exact-match rule
     * (same mechanism as {@code /all} and {@code /delete-all}), and a biller
     * id is 14 chars so it can never be {@code full} anyway. {@code /biller-info/all}
     * stays byte-identical to legacy.
     *
     * @return 200 {@code ApiResponse<List<BillerDetail>>}
     */
    @GetMapping("/biller-info/full")
    public ResponseEntity<ApiResponse<List<BillerDetail>>> getAllBillersFull() {
        log.info("API Request: GET /biller-info/full");

        List<BillerDetail> billers = billerInfoService.getAllBillersFull();

        return ResponseEntity.ok(ApiResponse.success(
                "Billers retrieved successfully",
                billers));
    }

    /**
     * Add-biller request body — legacy-identical nested DTO + constraints.
     */
    @Data
    public static class AddBillerRequest {
        @NotBlank(message = "Biller ID cannot be blank")
        @Size(min = 14, max = 14, message = "Biller ID must be exactly 14 characters")
        private String billerId;
    }
}
