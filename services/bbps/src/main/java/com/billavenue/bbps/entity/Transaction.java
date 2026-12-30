package com.billavenue.bbps.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code transactions} table — byte-compatible with the legacy entity
 * (BBPS-BACKEND {@code Transaction.java}, slice 9 / BEHAVIOR-MAP rows 29–32).
 *
 * <p>Field <b>declaration order</b> is part of the contract: these routes
 * serialize the entity directly (entity-leak routes, BEHAVIOR-MAP §2.4), so
 * the JSON property order mirrors legacy. {@code transactionDate} serializes
 * as an ISO-like <b>string</b> via {@code @JsonFormat} (legacy pin) while
 * every other {@code LocalDateTime} in the API stays a timestamp array
 * (JacksonConfig). {@code paymentResponse} carries the raw CU XML and is
 * {@code @JsonIgnore} — exactly as legacy.</p>
 *
 * <p>The live table (psql 2026-12-29: 0 rows, {@code transactions_pkey}
 * only, no FK on {@code user_id}) was created by legacy ddl-auto and is not
 * in flyway history — V8 creates it for H2 and is a no-op on production.</p>
 */
@Entity
@Table(name = "transactions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    private String billerId;

    private String billerName;

    private String transactionRefId;

    private String requestId;

    private String amount;

    private String customerMobile;

    private String consumerNumber;

    private String billNumber;

    private String paymentMode;

    private String paymentChannel;

    private String status;

    private String responseCode;

    private String responseMessage;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime transactionDate;

    @JsonIgnore
    @Column(columnDefinition = "TEXT")
    private String paymentResponse;
}
