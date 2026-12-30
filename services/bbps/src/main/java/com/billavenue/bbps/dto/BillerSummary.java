package com.billavenue.bbps.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Biller summary payload — legacy-identical field set and constructors
 * (3-arg constructor leaves {@code inputParams} null; 4-arg used by
 * {@code GET /biller-info/all}).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillerSummary {
    private String billerId;
    private String billerName;
    private String billerCategory;
    private List<InputParam> inputParams;

    /**
     * 3-arg constructor (add flow) — {@code inputParams} stays null.
     *
     * @param billerId biller id
     * @param billerName biller name
     * @param billerCategory biller category
     */
    public BillerSummary(final String billerId, final String billerName, final String billerCategory) {
        this.billerId = billerId;
        this.billerName = billerName;
        this.billerCategory = billerCategory;
    }

    /**
     * Input parameter summary row.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InputParam {
        private String paramName;
        private String dataType;
        private Boolean isOptional;
        private Integer minLength;
        private Integer maxLength;
    }
}
