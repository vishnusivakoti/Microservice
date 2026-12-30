package com.billavenue.bbps.entity;

import java.time.LocalDateTime;
import java.util.List;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code bill_payments} table — legacy-identical mapping (live schema
 * verified via psql 2026-12-27: 26 historical rows, {@code txn_ref_id} UNIQUE
 * via constraint {@code uk_iqjaps3lg61cahassoelskog1}, FK
 * {@code fk3r8ea6toxff65i35qx4yt8324} → users). The {@code respBillPeriod}
 * and {@code respDueDate} columns exist in the live table (and in this
 * mapping) even though the response DTO never populates them — the legacy
 * entity has the same dead fields.
 */
@Entity
@Table(name = "bill_payments")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String billerId;

    private String billerName;

    @Column(nullable = false)
    private String responseCode;

    private String responseReason;

    @Column(unique = true)
    private String txnRefId;

    private String approvalRefNumber;

    private String txnRespType;

    private String requestId;

    @OneToMany(mappedBy = "billPayment", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private List<BillPaymentInputParam> inputParams;

    private String custConvFee;

    private String respAmount;

    private String respBillDate;

    private String respBillNumber;

    private String respBillPeriod;

    private String respCustomerName;

    private String respDueDate;

    private String customerMobile;

    private String paymentMode;

    @Column(columnDefinition = "TEXT")
    private String rawRequest;

    @Column(columnDefinition = "TEXT")
    private String rawResponse;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
