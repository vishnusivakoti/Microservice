package com.billavenue.bbps.dto;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code complaintRegistrationReq} — 1:1 port of the legacy DTO (field names
 * and <b>declaration order</b> are the wire contract). Doc BBPS v2.8.5
 * 2720–2827: complaintType (Optional), participationType (Conditional),
 * agentId (Conditional), txnRefId (Mandatory), billerId (Conditional),
 * complaintDesc (Mandatory), servReason (Conditional), complaintDisposition
 * (Mandatory).
 *
 * <p><b>Legacy quirk replicated</b>: {@code customerMobile}/{@code fromDate}/
 * {@code toDate} carry <b>no {@code @XmlElement}</b> but the class is
 * {@code XmlAccessType.FIELD}, so JAXB <b>does marshal them</b> (element name
 * = field name) — the legacy comment "not sent to BillAvenue API" is wrong;
 * they go on the wire whenever the frontend supplies them. Kept for
 * byte-compat (they also feed the local audit row + SMS gating).</p>
 *
 * <p>No local validation — the CU enforces the doc rules (2729–2827).</p>
 */
@Data
@XmlRootElement(name = "complaintRegistrationReq")
@XmlAccessorType(XmlAccessType.FIELD)
public class ComplaintRegistrationRequest {

    @XmlElement(name = "complaintType")
    private String complaintType;

    @XmlElement(name = "participationType")
    private String participationType;

    @XmlElement(name = "agentId")
    private String agentId;

    @XmlElement(name = "txnRefId")
    private String txnRefId;

    @XmlElement(name = "billerId")
    private String billerId;

    @XmlElement(name = "complaintDesc")
    private String complaintDesc;

    @XmlElement(name = "servReason")
    private String servReason;

    @XmlElement(name = "complaintDisposition")
    private String complaintDisposition;

    // Legacy: no @XmlElement + FIELD access => these ARE marshalled with the
    // field name as element (replicated byte-compat, see class javadoc).
    private String customerMobile;

    private String fromDate;

    private String toDate;
}
