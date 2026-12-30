package com.billavenue.bbps.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * One row of the BillAvenue complaint-disposition reference list — the 8
 * dispositions D11–D32 from the sole coding reference, BBPS v2.8.5 doc
 * 3010–3043 (table seeded by Flyway V6; legacy has no such table — the list
 * used to live only in the frontend).
 *
 * <p>{@code code} and {@code parentDisposition} are <b>informational only</b>
 * (doc 3011–3012: "Disposition code, parent disposition should not to be used
 * in request it just for information purpose") — only {@code dispositionName}
 * may go on the wire in a complaint request. Nothing in the register/track
 * path validates against this table: the CU enforces the list upstream
 * (proven live: off-list value → {@code V5005 Incorrect disposition
 * description}), keeping the legacy passthrough byte-compat.</p>
 */
@Entity
@Table(name = "complaint_dispositions")
@Data
public class ComplaintDisposition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** D11…D32 — unique (doc 3016–3043). */
    @Column(name = "code", nullable = false, length = 8)
    private String code;

    /** The exact string that goes on the wire (doc "Disposition Name"). */
    @Column(name = "disposition_name", nullable = false, length = 255)
    private String dispositionName;

    /** Parent group text — never sent, information only (doc 3011–3012). */
    @Column(name = "parent_disposition", length = 500)
    private String parentDisposition;

    /** Doc table order (1–8) — controls dropdown ordering. */
    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;
}
