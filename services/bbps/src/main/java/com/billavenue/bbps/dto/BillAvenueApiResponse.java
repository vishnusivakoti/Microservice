package com.billavenue.bbps.dto;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * Optional XML wrapper BillAvenue may return around the encrypted payload —
 * legacy-identical mapping: {@code <ApiResponse><success>…<data>…}.
 */
@Data
@XmlRootElement(name = "ApiResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillAvenueApiResponse {

    @XmlElement(name = "success")
    private Boolean success;

    @XmlElement(name = "message")
    private String message;

    @XmlElement(name = "errorCode")
    private String errorCode;

    @XmlElement(name = "data")
    private String data;

    @XmlElement(name = "transactionId")
    private String transactionId;

    @XmlElement(name = "status")
    private String status;
}
