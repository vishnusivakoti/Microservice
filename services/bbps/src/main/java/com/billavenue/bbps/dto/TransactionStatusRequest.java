package com.billavenue.bbps.dto;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code transactionStatusReq} — 1:1 port of the legacy DTO (field names and
 * <b>declaration order</b> are the wire contract: JAXB marshals in field
 * order; doc BBPS v2.8.5 lines 2444–2472 show the three sample shapes).
 *
 * <p>XML element description (doc 2473–2533): {@code trackType} (Mandatory —
 * TRANS_REF_ID | MOBILE_NO | REQUEST_ID), {@code trackValue} (Mandatory —
 * length rules per track type), {@code from/toDate} (Conditional — Mandatory
 * for MOBILE_NO, YYYY-MM-DD). <b>No local validation</b>: the CU enforces
 * these itself, exactly like bill-fetch/bill-payment (compat-first).</p>
 */
@Data
@XmlRootElement(name = "transactionStatusReq")
@XmlAccessorType(XmlAccessType.FIELD)
public class TransactionStatusRequest {

    @XmlElement(name = "trackType")
    private String trackType;

    @XmlElement(name = "trackValue")
    private String trackValue;

    @XmlElement(name = "fromDate")
    private String fromDate;

    @XmlElement(name = "toDate")
    private String toDate;
}
