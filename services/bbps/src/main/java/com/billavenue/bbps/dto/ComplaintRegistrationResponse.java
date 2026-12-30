package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code complaintRegistrationResp} — 1:1 port of the legacy DTO. Declaration
 * order = JSON key order (Jackson, no {@code @JsonProperty} in legacy). Doc
 * BBPS v2.8.5 2834–2852.
 *
 * <p><b>Legacy gap kept</b>: the doc sample response (2841) also carries
 * {@code <transactionDetails/>} — the legacy DTO has no such field, so JAXB
 * drops it and the JSON never contains it (byte-compat first, reported).</p>
 */
@Data
@XmlRootElement(name = "complaintRegistrationResp")
@XmlAccessorType(XmlAccessType.FIELD)
public class ComplaintRegistrationResponse {

    @XmlElement(name = "complaintAssigned")
    private String complaintAssigned;

    @XmlElement(name = "complaintId")
    private String complaintId;

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "responseReason")
    private String responseReason;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** Error block (doc 2847–2850). */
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
