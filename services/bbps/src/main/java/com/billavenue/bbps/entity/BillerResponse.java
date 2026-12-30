package com.billavenue.bbps.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code biller_response} table — legacy-identical mapping (psql 2026-12-27:
 * bill_amount NOT NULL, bill_fetch_id NOT NULL + UNIQUE, amount_options TEXT
 * holds the Jackson-serialized amount-option list).
 */
@Entity
@Table(name = "biller_response")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillerResponse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bill_fetch_id", nullable = false)
    private BillFetch billFetch;

    @Column(nullable = false)
    private String billAmount;

    private String billNumber;

    private String billDate;

    private String billPeriod;

    private String customerName;

    private String dueDate;

    @Column(columnDefinition = "TEXT")
    private String amountOptions;
}
