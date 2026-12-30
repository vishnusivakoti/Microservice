package com.billavenue.bbps.dto;

import lombok.Data;

/**
 * One disposition as served by {@code GET /api/v1/billavenue/complaints/
 * dispositions} — JSON key order = declaration order (Jackson).
 *
 * <p>Field names are chosen so the frontend can map 1:1 onto its previous
 * hardcoded list ({@code code} + {@code name}); {@code parentDisposition} is
 * the doc's informational parent group (doc 3011–3012 — never sent in a
 * complaint request).</p>
 */
@Data
public class ComplaintDispositionResponse {

    /** D11…D32 (doc 3016–3043). */
    private String code;

    /** Exact wire string — the only part used in a register request. */
    private String name;

    /** Parent group text, information only (doc 3011–3012). */
    private String parentDisposition;

    /** No-arg constructor for Jackson. */
    public ComplaintDispositionResponse() {
    }

    /**
     * @param code              disposition code
     * @param name              disposition name (wire value)
     * @param parentDisposition parent group text
     */
    public ComplaintDispositionResponse(final String code, final String name,
                                        final String parentDisposition) {
        this.code = code;
        this.name = name;
        this.parentDisposition = parentDisposition;
    }
}
