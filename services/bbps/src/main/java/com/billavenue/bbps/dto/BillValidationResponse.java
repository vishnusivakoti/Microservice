package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code billValidationResponse} — 1:1 port of the legacy DTO. <b>Declaration
 * order = JSON key order</b> (Jackson, no {@code @JsonProperty} in legacy):
 * approvalRefNo, responseCode, responseReason, complianceCode,
 * complianceReason, additionalInfo, billerPlanResponseParam, errorInfo.
 *
 * <p>Note the legacy order differs from the doc XML sample (3124–3150 puts
 * responseCode first) — JSON serialization follows the <b>legacy</b>
 * declaration for byte-compat; XML parsing is by element name so both orders
 * parse. Likewise {@code BillerPlanInfo} declares planType before planInfo
 * while the doc JSON sample (3236–3250) shows the reverse — legacy order
 * kept, reported as a doc/legacy gap.</p>
 *
 * <p>Doc BBPS v2.8.5 3121–3167 (elements), 3175–3199 (BVR/VE error codes),
 * 3218–3277 (JSON sample).</p>
 */
@Data
@XmlRootElement(name = "billValidationResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillValidationResponse {

    @XmlElement(name = "approvalRefNo")
    private String approvalRefNo;

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "responseReason")
    private String responseReason;

    @XmlElement(name = "complianceCode")
    private String complianceCode;

    @XmlElement(name = "complianceReason")
    private String complianceReason;

    @XmlElement(name = "additionalInfo")
    private AdditionalInfo additionalInfo;

    @XmlElement(name = "billerPlanResponseParam")
    private BillerPlanResponseParam billerPlanResponseParam;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** Any additional info passed by the biller (doc 3166–3167). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AdditionalInfo {

        @XmlElement(name = "info")
        private List<Info> info;
    }

    /** Key/value pair — reused for additionalInfo and planInfo. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Info {

        @XmlElement(name = "infoName")
        private String infoName;

        @XmlElement(name = "infoValue")
        private String infoValue;
    }

    /** Plan block of the validation response (doc JSON 3233–3276). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerPlanResponseParam {

        @XmlElement(name = "billerPlanInfo")
        private List<BillerPlanInfo> billerPlanInfo;
    }

    /** One plan: legacy declares planType first (doc JSON shows reverse). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerPlanInfo {

        @XmlElement(name = "planType")
        private String planType;

        @XmlElement(name = "planInfo")
        private List<Info> planInfo;
    }

    /** Error block (doc 3153–3159, 3175–3199). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {

        @XmlElement(name = "error")
        private List<Error> error;
    }

    /** One error entry. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {

        @XmlElement(name = "errorCode")
        private String errorCode;

        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }
}
