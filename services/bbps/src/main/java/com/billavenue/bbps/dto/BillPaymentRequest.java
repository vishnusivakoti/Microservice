package com.billavenue.bbps.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.XmlType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@code billPaymentRequest} — 1:1 port of the legacy DTO. The
 * {@link XmlType#propOrder()} lists are the <b>wire contract</b>: JAXB
 * marshals in propOrder, so the outbound XML element order is exactly
 * {@code agentId, billerAdhoc, agentDeviceInfo, customerInfo, billerId,
 * inputParams, billerResponse, additionalInfo, planDetails, paymentRefId,
 * amountInfo, paymentMethod, paymentInfo} (legacy BillPaymentRequest.java:16-18).
 *
 * <p>Field declaration order is the <b>JSON contract</b> (Jackson declaration
 * order): {@code agentId, billerId, billerAdhoc, …} — verified byte-identical
 * against the live legacy {@code /generate-payment-request} response captured
 * 2026-12-27 (see BillPaymentByteCompatTest fixture).</p>
 *
 * <p>No bean validation on purpose — the BillAvenue CU enforces the document
 * rules (E031 mobile, E049 PAN ≥ 50k cash, …), same principle as slice 3.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@XmlRootElement(name = "billPaymentRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"agentId", "billerAdhoc", "agentDeviceInfo", "customerInfo", "billerId",
                      "inputParams", "billerResponse", "additionalInfo", "planDetails", "paymentRefId",
                      "amountInfo", "paymentMethod", "paymentInfo"})
public class BillPaymentRequest {

    @XmlElement(name = "agentId")
    private String agentId;

    @XmlElement(name = "billerId")
    private String billerId;

    @XmlElement(name = "billerAdhoc")
    private Boolean billerAdhoc;

    @XmlElement(name = "agentDeviceInfo")
    private AgentDeviceInfo agentDeviceInfo;

    @XmlElement(name = "customerInfo")
    private CustomerInfo customerInfo;

    @XmlElement(name = "inputParams")
    private InputParams inputParams;

    @XmlElement(name = "billerResponse")
    private BillerResponse billerResponse;

    @XmlElement(name = "additionalInfo")
    private AdditionalInfo additionalInfo;

    @XmlElement(name = "planDetails")
    private PlanDetails planDetails;

    @XmlElement(name = "paymentRefId")
    private String paymentRefId;

    @XmlElement(name = "amountInfo")
    private AmountInfo amountInfo;

    @XmlElement(name = "paymentMethod")
    private PaymentMethod paymentMethod;

    @XmlElement(name = "paymentInfo")
    private PaymentInfo paymentInfo;

    /**
     * User-entered payment amount (fix 2, user decision 2026-12-27): the
     * value the agent typed for {@code billerPaymentExactness = "Exact and
     * above"} billers. Same units as {@code amountInfo.amount} (whole paise).
     * When present and non-blank it wins over {@code amountInfo.amount} in
     * {@code makePayment} (client-provided value always wins, same rule as
     * CCF1). JSON-only: {@code @XmlTransient} keeps it off the BillAvenue
     * wire (not in propOrder), {@code NON_NULL} keeps the byte-pinned
     * {@code /generate-payment-request} response byte-identical when unset.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @XmlTransient
    private String paidAmount;

    /**
     * Plan block sent by direct-payment clients under this key (fix 4 — the
     * user's sample body contains {@code planDetailsType} where no DTO had
     * the field, so raw Jackson rejected the whole body with 400). Same
     * {@code {Id, type}} shape as {@link PlanDetails}. Accepted for parsing
     * but deliberately <b>not forwarded</b>: legacy never populated
     * {@code <planDetails>} either (grep over the legacy source: no
     * {@code setPlanDetails}) and the doc's payment request example
     * (BBPS v2.8.5 3563–3760) has no planDetails element — the outbound XML
     * therefore stays exactly what legacy sent. JSON-only + NON_NULL for the
     * same byte-compat reasons as {@code paidAmount}.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @XmlTransient
    private PlanDetails planDetailsType;

    /** Device block — wire order ip, initChannel, mac, app, imei, os (legacy propOrder). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(propOrder = {"ip", "initChannel", "mac", "app", "imei", "os"})
    public static class AgentDeviceInfo {
        @XmlElement(name = "ip")
        private String ip;

        @XmlElement(name = "initChannel")
        private String initChannel;

        @XmlElement(name = "mac")
        private String mac;

        @XmlElement(name = "app")
        private String app;

        @XmlElement(name = "imei")
        private String imei;

        @XmlElement(name = "os")
        private String os;
    }

    /**
     * Customer block — {@code REMITTER_NAME} is the doc's remitter rule
     * (BBPS v2.8.5 lines 996-1004: mandatory &gt; ₹50k), element name is the
     * legacy uppercase literal.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(propOrder = {"REMITTER_NAME", "customerMobile", "customerEmail", "customerAdhaar", "customerPan"})
    public static class CustomerInfo {
        @XmlElement(name = "REMITTER_NAME")
        @com.fasterxml.jackson.annotation.JsonProperty("REMITTER_NAME")
        private String REMITTER_NAME;

        @XmlElement(name = "customerMobile")
        private String customerMobile;

        @XmlElement(name = "customerEmail")
        private String customerEmail;

        @XmlElement(name = "customerAdhaar")
        private String customerAdhaar;

        @XmlElement(name = "customerPan")
        private String customerPan;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class InputParams {
        @XmlElement(name = "input")
        private List<Input> input;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Input {
        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }

    /** Amount block — XML order = declaration order (no propOrder in legacy). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AmountInfo {
        @XmlElement(name = "amount")
        private Long amount;

        @XmlElement(name = "currency")
        private Integer currency;

        @XmlElement(name = "custConvFee")
        private Integer custConvFee;

        @XmlElement(name = "CCF1")
        @com.fasterxml.jackson.annotation.JsonProperty("CCF1")
        private String CCF1;

        @XmlElement(name = "amountTags")
        private List<AmountTag> amountTags;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AmountTag {
        @XmlElement(name = "tagName")
        private String tagName;

        @XmlElement(name = "tagValue")
        private String tagValue;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PaymentMethod {
        @XmlElement(name = "paymentMode")
        private String paymentMode;

        @XmlElement(name = "quickPay")
        private String quickPay = "N";

        @XmlElement(name = "splitPay")
        private String splitPay = "N";
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(propOrder = {"info"})
    public static class PaymentInfo {
        // Kept for JSON compatibility only. BillAvenue ignores this tag; the account
        // info must be sent as an <info> entry named "Payment Account Info".
        @XmlTransient
        @com.fasterxml.jackson.annotation.JsonProperty("PAYMENT_ACCOUNT_INFO")
        private String PAYMENT_ACCOUNT_INFO;

        @XmlElement(name = "info")
        private List<Info> info;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Info {
        @XmlElement(name = "infoName")
        private String infoName;

        @XmlElement(name = "infoValue")
        private String infoValue;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerResponse {
        @XmlElement(name = "billAmount")
        private String billAmount;

        @XmlElement(name = "billDate")
        private String billDate;

        @XmlElement(name = "billNumber")
        private String billNumber;

        @XmlElement(name = "billPeriod")
        private String billPeriod;

        @XmlElement(name = "customerName")
        private String customerName;

        @XmlElement(name = "dueDate")
        private String dueDate;

        @XmlElement(name = "amountOptions")
        private AmountOptions amountOptions;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AmountOptions {
        @XmlElement(name = "option")
        private List<Option> option;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Option {
        @XmlElement(name = "amountName")
        private String amountName;

        @XmlElement(name = "amountValue")
        private String amountValue;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AdditionalInfo {
        @XmlElement(name = "info")
        private List<Info> info;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class PlanDetails {
        @XmlElement(name = "Id")
        // JSON side: the wire key is the XML-cased "Id" (the user's direct-
        // payment body sends planDetailsType {"Id": …, "type": …}); Jackson
        // would otherwise derive "id" from Lombok's getId() and reject the
        // body (raw mapper, FAIL_ON_UNKNOWN on). The legacy getter-derived
        // "id" spelling stays accepted via the alias.
        @JsonProperty("Id")
        @JsonAlias("id")
        private String Id;

        @XmlElement(name = "type")
        private String type;
    }
}
