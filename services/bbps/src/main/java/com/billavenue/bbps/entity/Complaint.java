package com.billavenue.bbps.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * Complaint audit row — 1:1 port of the legacy entity (table {@code complaints},
 * column names, lengths, enum handling and defaults match the <b>live</b> table
 * verified via psql 2026-12-27: 12 columns, {@code complaints_pkey} on id,
 * {@code complaints_status_check} (PENDING/RESOLVED), 0 rows).
 *
 * <p>Unlike bill-fetch/bill-payment saves, the legacy complaint save is
 * <b>not auth-gated</b> (no user lookup — {@code ComplaintService} lines
 * 191–209) and has no user_id column; replicated byte-compat.</p>
 */
@Entity
@Table(name = "complaints")
@Data
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "complaint_id")
    private String complaintId;

    @Column(name = "complaint_type")
    private String complaintType;

    @Column(name = "txn_ref_id")
    private String txnRefId;

    @Column(name = "complaint_desc", length = 500)
    private String complaintDesc;

    @Column(name = "complaint_disposition", length = 500)
    private String complaintDisposition;

    @Column(name = "customer_mobile")
    private String customerMobile;

    @Column(name = "from_date")
    private String fromDate;

    @Column(name = "to_date")
    private String toDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ComplaintStatus status = ComplaintStatus.PENDING;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    /** Legacy status enum (CHECK constraint on the live table). */
    public enum ComplaintStatus {
        PENDING, RESOLVED
    }
}
