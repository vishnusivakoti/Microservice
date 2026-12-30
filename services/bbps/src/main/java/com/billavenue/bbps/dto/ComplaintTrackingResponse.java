package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code complaintTrackingResp} — 1:1 port of the legacy DTO (declaration
 * order = JSON key order). Doc BBPS v2.8.5 2905–2939: complaintId,
 * complaintRemarks, responseCode, responseReason, complaintStatus, plus
 * errorInfo/complaintAssigned in the element table (2918, 2928).
 */
@Data
@XmlRootElement(name = "complaintTrackingResp")
@XmlAccessorType(XmlAccessType.FIELD)
public class ComplaintTrackingResponse {

    @XmlElement(name = "complaintAssigned")
    private String complaintAssigned;

    @XmlElement(name = "complaintId")
    private String complaintId;

    @XmlElement(name = "complaintRemarks")
    private String complaintRemarks;

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "responseReason")
    private String responseReason;

    @XmlElement(name = "complaintStatus")
    private String complaintStatus;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** Error block (doc 2918–2927). */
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
