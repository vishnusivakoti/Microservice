package com.billavenue.bbps.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code bill_payment_input_params} table — legacy-identical mapping (psql
 * 2026-12-27: param_name/param_value/bill_payment_id all NOT NULL, FK
 * {@code fkfdloctlqcmw2u0s0rrk5e99xy} → bill_payments).
 */
@Entity
@Table(name = "bill_payment_input_params")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillPaymentInputParam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bill_payment_id", nullable = false)
    private BillPayment billPayment;

    @Column(nullable = false)
    private String paramName;

    @Column(nullable = false)
    private String paramValue;
}
