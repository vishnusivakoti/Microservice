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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code bill_fetch} table — legacy-identical mapping (live schema verified
 * via psql 2026-12-27: id nextval PK, user_id FK → users, TEXT columns for
 * raw/JSON payloads, created_at NOT NULL without default).
 */
@Entity
@Table(name = "bill_fetch")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillFetch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String billerId;

    private String billerName;

    private String responseCode;

    private String requestId;

    @OneToMany(mappedBy = "billFetch", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private List<BillFetchInputParam> inputParams;

    @OneToOne(mappedBy = "billFetch", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private BillerResponse billerResponse;

    @Column(columnDefinition = "TEXT")
    private String additionalInfo;

    @Column(columnDefinition = "TEXT")
    private String rawResponse;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
