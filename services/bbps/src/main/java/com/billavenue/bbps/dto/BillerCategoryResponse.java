package com.billavenue.bbps.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One row of {@code GET /api/v1/billavenue/biller-categories} — the backend's
 * copy of the frontend's former hardcoded category list (PayBills.tsx:65-72;
 * user directive 2026-12-27). JSON key order = declaration order.
 *
 * <p>Additive route (legacy has no categories endpoint); the frontend maps
 * {@code categoryName} straight onto its previous {@code string[]}.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillerCategoryResponse {

    /** Canonical category name, e.g. {@code "Electricity"}. */
    private String categoryName;
}
