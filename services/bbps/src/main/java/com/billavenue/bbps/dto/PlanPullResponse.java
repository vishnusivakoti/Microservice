package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code planDetailsResponse} — 1:1 port of the legacy DTO (declaration
 * order = JSON key order). Doc BBPS v2.8.5 3294–3338 (XML sample),
 * 3348–3458 (JSON sample), 3526–3545 (response parameter table),
 * 3547–3554 (PP001–PP005 error codes).
 *
 * <p><b>Legacy quirk kept</b>: {@code errorInfo} is declared but the service
 * <b>throws before unmarshalling</b> whenever the decrypted body contains
 * {@code <errorInfo>} (legacy {@code PlanPullService} lines 98–114) — so on
 * this route the field is effectively always {@code null} in JSON; reported
 * as a gap.</p>
 *
 * <p><b>Doc/legacy gap kept</b>: {@code amountInRupees} is a {@code String}
 * here, so JSON emits {@code "500.0"} while the doc JSON sample (3363) shows
 * a bare number — legacy parity wins for byte-compat.</p>
 */
@Data
@XmlRootElement(name = "planDetailsResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class PlanPullResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "planDetails")
    private List<PlanDetail> planDetails;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** One plan row (doc 3298–3320). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PlanDetail {

        @XmlElement(name = "planId")
        private String planId;

        @XmlElement(name = "billerId")
        private String billerId;

        @XmlElement(name = "categoryType")
        private String categoryType;

        @XmlElement(name = "categorySubType")
        private String categorySubType;

        @XmlElement(name = "amountInRupees")
        private String amountInRupees;

        @XmlElement(name = "planDesc")
        private String planDesc;

        @XmlElement(name = "planAddnlInfo")
        private PlanAddnlInfo planAddnlInfo;

        @XmlElement(name = "effectiveFrom")
        private String effectiveFrom;

        @XmlElement(name = "effectiveTo")
        private String effectiveTo;

        @XmlElement(name = "status")
        private String status;
    }

    /** Additional plan tags (doc 3305–3316). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PlanAddnlInfo {

        @XmlElement(name = "paramTag")
        private List<ParamTag> paramTag;
    }

    /** One {@code paramName}/{@code paramValue} tag. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ParamTag {

        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }

    /** Error block (doc 3479–3484) — reached only via the legacy throw path. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {

        @XmlElement(name = "error")
        private List<Error> error;
    }

    /** One error entry (P001–P005 / doc 3547–3554). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {

        @XmlElement(name = "errorCode")
        private String errorCode;

        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }
}
