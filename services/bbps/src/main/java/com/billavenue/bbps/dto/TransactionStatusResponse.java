package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code transactionStatusResp} — 1:1 port of the legacy DTO. Declaration
 * order is both the XML parse contract and the JSON key order (Jackson uses
 * declaration order; legacy has no {@code @JsonProperty} annotations here).
 *
 * <p>Doc reference BBPS v2.8.5: success sample 2539–2600, invalid sample
 * 2605–2615, element table 2617–2645. Note {@code txnList} is a repeated
 * element (one {@code <txnList>} per transaction, doc sample 2543–2599), and
 * each txn's {@code inputParams} is repeated too (2552–2592).</p>
 */
@Data
@XmlRootElement(name = "transactionStatusResp")
@XmlAccessorType(XmlAccessType.FIELD)
public class TransactionStatusResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "responseReason")
    private String responseReason;

    @XmlElement(name = "txnList")
    private List<TxnInfo> txnList;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /**
     * One transaction row — element order matches the legacy DTO exactly
     * (doc 2544–2598).
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class TxnInfo {

        @XmlElement(name = "agentId")
        private String agentId;

        @XmlElement(name = "amount")
        private String amount;

        @XmlElement(name = "billerId")
        private String billerId;

        @XmlElement(name = "txnDate")
        private String txnDate;

        @XmlElement(name = "txnReferenceId")
        private String txnReferenceId;

        @XmlElement(name = "txnStatus")
        private String txnStatus;

        @XmlElement(name = "mobile")
        private String mobile;

        @XmlElement(name = "approvalRefNumber")
        private String approvalRefNumber;

        @XmlElement(name = "inputParams")
        private List<InputParam> inputParams;

        @XmlElement(name = "txnRespType")
        private String txnRespType;

        @XmlElement(name = "custConvFee")
        private String custConvFee;

        @XmlElement(name = "respBillNumber")
        private String respBillNumber;

        @XmlElement(name = "respBillPeriod")
        private String respBillPeriod;

        @XmlElement(name = "respCustomerName")
        private String respCustomerName;

        @XmlElement(name = "respDueDate")
        private String respDueDate;
    }

    /** One input param pair (doc 2552–2592: repeated {@code <inputParams>}). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class InputParam {

        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }

    /** Error block (doc 2609–2614 / 2620–2623). */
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
