package com.billavenue.bbps.entity;

import java.time.LocalDateTime;
import java.util.List;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code biller_info} table — legacy-identical mapping (assigned String PK of
 * 14 chars, TEXT columns for raw/JSON payloads, one-to-many children with
 * cascade ALL + orphan removal). Live schema verified via psql 2026-12-26.
 */
@Entity
@Table(name = "biller_info")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillerInfo {

    @Id
    @Column(length = 14)
    private String billerId;

    @Column(nullable = false)
    private String billerName;

    private String billerAliasName;

    private String billerCategory;

    private String billerAdhoc;

    private String billerCoverage;

    private String billerFetchRequirement;

    private String billerPaymentExactness;

    private String billerSupportBillValidation;

    @OneToMany(mappedBy = "billerInfo", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private List<BillerInputParam> billerInputParams;

    private String billerAmountOptions;

    @OneToMany(mappedBy = "billerInfo", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private List<BillerPaymentMode> billerPaymentModes;

    private String rechargeAmountInValidationRequest;

    private Boolean supportPendingStatus;

    private Boolean supportDeemed;

    private String billerTimeout;

    @OneToMany(mappedBy = "billerInfo", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true)
    private List<BillerPaymentChannel> billerPaymentChannels;

    @Column(columnDefinition = "TEXT")
    private String billerAdditionalInfo;

    @Column(columnDefinition = "TEXT")
    private String billerAdditionalInfoPayment;

    @Column(columnDefinition = "TEXT")
    private String planAdditionalInfo;

    private String planMdmRequirement;

    private String billerResponseType;

    private String billerStatus;

    @Column(columnDefinition = "TEXT")
    private String rawResponse;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
