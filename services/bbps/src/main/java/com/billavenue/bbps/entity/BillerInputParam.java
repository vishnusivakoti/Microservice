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
 * {@code biller_input_params} row — legacy-identical mapping.
 */
@Entity
@Table(name = "biller_input_params")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillerInputParam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "biller_id", nullable = false)
    private BillerInfo billerInfo;

    @Column(nullable = false)
    private String paramName;

    private String dataType;

    private String isOptional;

    private String minLength;

    private String maxLength;

    private String visibility;
}
