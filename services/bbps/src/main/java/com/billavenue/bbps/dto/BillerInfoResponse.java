package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * MDM biller-info response — legacy-identical JAXB mapping (element names
 * preserved exactly, including legacy typos such as {@code billerFetchRequiremet},
 * because BillAvenue sends those names on the wire).
 */
@Data
@XmlRootElement(name = "billerInfoResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillerInfoResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "biller")
    private List<Biller> biller;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /**
     * Nested {@code errorInfo} wrapper.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {
        @XmlElement(name = "error")
        private List<Error> error;
    }

    /**
     * One error entry.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {
        @XmlElement(name = "errorCode")
        private String errorCode;

        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }

    /**
     * One biller definition.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Biller {

        @XmlElement(name = "billerId")
        private String billerId;

        @XmlElement(name = "billerAliasName")
        private String billerAliasName;

        @XmlElement(name = "billerName")
        private String billerName;

        @XmlElement(name = "billerCategory")
        private String billerCategory;

        @XmlElement(name = "billerAdhoc")
        private String billerAdhoc;

        @XmlElement(name = "billerCoverage")
        private String billerCoverage;

        @XmlElement(name = "billerFetchRequiremet")
        private String billerFetchRequiremet;

        @XmlElement(name = "billerPaymentExactness")
        private String billerPaymentExactness;

        @XmlElement(name = "billerSupportBillValidation")
        private String billerSupportBillValidation;

        @XmlElement(name = "supportPendingStatus")
        private String supportPendingStatus;

        @XmlElement(name = "supportDeemed")
        private String supportDeemed;

        @XmlElement(name = "billerStatus")
        private String billerStatus;

        @XmlElement(name = "billerTimeout")
        private String billerTimeout;

        @XmlElement(name = "billerInputParams")
        private BillerInputParams billerInputParams;

        @XmlElement(name = "billerAdditionalInfo")
        private String billerAdditionalInfo;

        @XmlElement(name = "billerAmountOptions")
        private String billerAmountOptions;

        @XmlElement(name = "billerPaymentModes")
        private BillerPaymentModes billerPaymentModes;

        @XmlElement(name = "billerDescription")
        private String billerDescription;

        @XmlElement(name = "rechargeAmountInValidationRequest")
        private String rechargeAmountInValidationRequest;

        @XmlElement(name = "billerPaymentChannels")
        private BillerPaymentChannels billerPaymentChannels;

        @XmlElement(name = "billerAdditionalInfoPayment")
        private BillerAdditionalInfoPayment billerAdditionalInfoPayment;

        @XmlElement(name = "planAdditionalInfo")
        private PlanAdditionalInfo planAdditionalInfo;

        @XmlElement(name = "planMdmRequirement")
        private String planMdmRequirement;

        @XmlElement(name = "billerResponseType")
        private String billerResponseType;

        @XmlElement(name = "billerPlanResponseParams")
        private String billerPlanResponseParams;

        @XmlElement(name = "interchangeFeeCCF1")
        private InterchangeFeeCCF1 interchangeFeeCCF1 = new InterchangeFeeCCF1();
    }

    /**
     * Structured {@code <interchangeFeeCCF1>} fee block (doc 3578–3585;
     * remediation-guide §5 / P1 — user decision 2026-12-30).
     *
     * <p>Legacy typed this field as a {@code String}, so JAXB collapsed the
     * nested fee elements to the block's indentation text
     * ({@code "\n        "}) and the six fee values were lost in JSON even
     * though the overall response was {@code 000}. The block is now mapped
     * to this DTO in <b>both</b> directions (JAXB parse of the MDM XML and
     * Jackson serialisation of {@code GET /biller-info/{id}}), preserving the
     * decimal fields as text exactly as they arrive ({@code "0.00"}, not
     * {@code 0.0}).</p>
     *
     * <p>The field on {@link Biller} is initialised (never {@code null}) so a
     * biller whose MDM response carries no fee block serialises as the
     * documented empty object {@code {"interchangeFeeCCF1":{}}}
     * ({@code Plan Pull!G4}) instead of {@code null}. The CCF1 fee maths
     * reads the fees straight from {@code biller_info.raw_response}, so this
     * DTO is response shape only — it never feeds a calculation.</p>
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class InterchangeFeeCCF1 {

        @XmlElement(name = "feeCode")
        private String feeCode;

        @XmlElement(name = "feeDirection")
        private String feeDirection;

        @XmlElement(name = "flatFee")
        private String flatFee;

        @XmlElement(name = "percentFee")
        private String percentFee;

        @XmlElement(name = "feeMinAmt")
        private String feeMinAmt;

        @XmlElement(name = "feeMaxAmt")
        private String feeMaxAmt;
    }

    /**
     * Wrapper for {@code billerInputParams}.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerInputParams {
        @XmlElement(name = "paramInfo")
        private List<ParamInfo> paramInfo;
    }

    /**
     * One input-parameter definition.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ParamInfo {
        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "dataType")
        private String dataType;

        @XmlElement(name = "isOptional")
        private String isOptional;

        @XmlElement(name = "minLength")
        private String minLength;

        @XmlElement(name = "maxLength")
        private String maxLength;

        @XmlElement(name = "regEx")
        private String regEx;

        @XmlElement(name = "visibility")
        private String visibility;

        @XmlElement(name = "values")
        private String values;
    }

    /**
     * Wrapper for {@code billerPaymentModes}.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerPaymentModes {
        @XmlElement(name = "paymentModeInfo")
        private List<PaymentModeInfo> paymentModeInfo;
    }

    /**
     * One payment mode.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PaymentModeInfo {
        @XmlElement(name = "paymentMode")
        private String paymentMode;

        @XmlElement(name = "minAmount")
        private String minAmount;

        @XmlElement(name = "maxAmount")
        private String maxAmount;
    }

    /**
     * Wrapper for {@code billerPaymentChannels}.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerPaymentChannels {
        @XmlElement(name = "paymentChannelInfo")
        private List<PaymentChannelInfo> paymentChannelInfo;
    }

    /**
     * One payment channel.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PaymentChannelInfo {
        @XmlElement(name = "paymentChannelName")
        private String paymentChannelName;

        @XmlElement(name = "minAmount")
        private String minAmount;

        @XmlElement(name = "maxAmount")
        private String maxAmount;
    }

    /**
     * Wrapper for {@code billerAdditionalInfoPayment}.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerAdditionalInfoPayment {
        @XmlElement(name = "paramInfo")
        private List<ParamInfo> paramInfo;
    }

    /**
     * Wrapper for {@code planAdditionalInfo}.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PlanAdditionalInfo {
        @XmlElement(name = "paramInfo")
        private List<ParamInfo> paramInfo;
    }
}
