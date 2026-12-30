package com.billavenue.bbps.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code ExtBillPayResponse} — 1:1 port of the legacy DTO. Jackson
 * declaration order = JSON key order (verified against the doc's sample
 * response and pinned in BillPaymentByteCompatTest):
 * {@code responseCode, responseReason, txnRefId, requestId,
 * approvalRefNumber, txnRespType, respAmount, respBillDate,
 * respBillNumber, respCustomerName, custConvFee, errorInfo,
 * vErrorRootVO}.
 *
 * <p><b>Deliberately absent</b> (legacy dropped them even though the document
 * lists them as conditional response elements — BBPS v2.8.5 lines 2215-2228):
 * {@code inputParams}, {@code RespBillPeriod}, {@code RespDueDate}. Adding
 * them would change every payment response's bytes vs today's legacy —
 * reported as a gap, kept for byte-compat.</p>
 */
@Data
@XmlRootElement(name = "ExtBillPayResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonIgnoreProperties(ignoreUnknown = true)
public class BillPaymentResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "responseReason")
    private String responseReason;

    @XmlElement(name = "txnRefId")
    private String txnRefId;

    @XmlElement(name = "requestId")
    private String requestId;

    @XmlElement(name = "approvalRefNumber")
    private String approvalRefNumber;

    @XmlElement(name = "txnRespType")
    private String txnRespType;

    @XmlElement(name = "RespAmount")
    private String respAmount;

    @XmlElement(name = "RespBillDate")
    private String respBillDate;

    @XmlElement(name = "RespBillNumber")
    private String respBillNumber;

    @XmlElement(name = "RespCustomerName")
    private String respCustomerName;

    @XmlElement(name = "CustConvFee")
    private String custConvFee;

    @XmlElement(name = "errorInfo")
    @JsonProperty("errorInfo")
    private ErrorInfo errorInfo;

    @JsonProperty("vErrorRootVO")
    private ErrorInfo vErrorRootVO;

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {
        @XmlElement(name = "error")
        private List<Error> error;
    }

    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {
        @XmlElement(name = "errorCode")
        private String errorCode;

        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }
}
