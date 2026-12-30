package com.billavenue.bbps.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * One row of the bill-category reference list — the 28 categories the
 * frontend used to hardcode (PayBills.tsx:65-72), moved into the backend by
 * Flyway V7 (user directive 2026-12-27). Additive: legacy has no such table.
 *
 * <p>{@code categoryName} is the canonical spelling: add-biller resolution
 * ({@code BillerInfoService.resolveCategory}) maps MDM values onto it
 * case-insensitively so the frontend's category grid groups billers under
 * one card. Unknown-but-nonblank MDM categories are appended here at
 * add-time (the list grows with MDM reality).</p>
 */
@Entity
@Table(name = "biller_categories")
@Data
public class BillerCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Canonical category name — unique, e.g. {@code "Mobile Prepaid"}. */
    @Column(name = "category_name", nullable = false, length = 255)
    private String categoryName;

    /** Frontend display order (V7 seed order, 1–28). */
    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;
}
