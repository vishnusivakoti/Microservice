package com.billavenue.bbps.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.billavenue.bbps.common.ApiResponse;

/**
 * Slice 0 health endpoint {@code GET /api/v1/billavenue/health} — byte-compatible
 * with the legacy BillerInfoController.health(): message {@code "Success"},
 * data {@code "BillAvenue Integration Service is running"}.
 *
 * <p>Note: the container watchdog probes {@code /actuator/health} instead;
 * this route exists purely for frontend/endpoint-matrix parity.</p>
 */
@RestController
@RequestMapping("/api/v1/billavenue")
public class HealthController {

    /**
     * Liveness-style info endpoint kept for API parity.
     *
     * @return 200 envelope with the legacy message string
     */
    @GetMapping("/health")
    public ResponseEntity<ApiResponse<String>> health() {
        return ResponseEntity.ok(
                ApiResponse.success("BillAvenue Integration Service is running")
        );
    }
}
