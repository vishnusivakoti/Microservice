package com.billavenue.bbps.controller;

import java.util.Arrays;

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
import com.billavenue.bbps.dto.PlanPullRequest;
import com.billavenue.bbps.dto.PlanPullResponse;
import com.billavenue.bbps.service.PlanPullService;

/**
 * Plan Pull endpoints under {@code /api/v1/billavenue} — routes, messages
 * and quirks byte-compatible with the legacy {@code PlanPullController}
 * (read the legacy source in full before changing anything here):
 *
 * <ul>
 *   <li>{@code POST /plan-pull} + {@code GET /plan-pull/{billerId}} → message
 *       {@code "Plan details retrieved successfully"} (the GET builds a
 *       one-element list, legacy lines 37–38);</li>
 *   <li><b>⚠️ NO try/catch</b> (legacy lines 25–31): a service failure
 *       propagates as {@code BillAvenueException} → global handler →
 *       <b>HTTP 400</b> + {@code ApiResponse.error(msg)} (message == error)
 *       — this route is deliberately NOT 200-on-error, unlike
 *       bill-validation/complaints;</li>
 *   <li>the billerId-size log sits before any guard (legacy line 26): a null
 *       list NPEs → catch-all 500 (generic message, approved 🔧 redaction);</li>
 *   <li>no bean validation (doc 3521–3524: billerId only, multiple allowed).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class PlanPullController {

    private static final Logger log = LoggerFactory.getLogger(PlanPullController.class);

    private final PlanPullService planPullService;

    /**
     * @param planPullService plan pull business logic
     */
    public PlanPullController(final PlanPullService planPullService) {
        this.planPullService = planPullService;
    }

    /**
     * Pulls plans for the billers in the body.
     *
     * @param request body with 1..n biller ids
     * @return 200 on success; on failure the exception propagates → 400
     *         (legacy no-catch contract)
     */
    @PostMapping("/plan-pull")
    public ResponseEntity<ApiResponse<PlanPullResponse>> getPlanDetails(
            @RequestBody final PlanPullRequest request) {
        log.info("API Request: POST /plan-pull for {} biller(s)",
                request.getBillerId().size());

        final PlanPullResponse response = planPullService.getPlanDetails(request);

        return ResponseEntity.ok(ApiResponse.success(
                "Plan details retrieved successfully", response));
    }

    /**
     * Pulls plans for a single biller by path variable (legacy GET route —
     * one-element list, legacy lines 37–38).
     *
     * @param billerId biller id
     * @return 200 on success; on failure the exception propagates → 400
     *         (legacy no-catch contract)
     */
    @GetMapping("/plan-pull/{billerId}")
    public ResponseEntity<ApiResponse<PlanPullResponse>> getPlanDetailsByPath(
            @PathVariable final String billerId) {
        log.info("API Request: GET /plan-pull/{}", billerId);

        final PlanPullRequest request = new PlanPullRequest();
        request.setBillerId(Arrays.asList(billerId));

        final PlanPullResponse response = planPullService.getPlanDetails(request);

        return ResponseEntity.ok(ApiResponse.success(
                "Plan details retrieved successfully", response));
    }
}
