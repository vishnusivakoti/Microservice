package com.billavenue.bbps.dto;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code complaintTrackingReq} — 1:1 port of the legacy DTO. Doc BBPS v2.8.5
 * 2900–2903: single element {@code complaintId} (the id returned by the
 * register response, doc 2896–2898).
 */
@Data
@XmlRootElement(name = "complaintTrackingReq")
@XmlAccessorType(XmlAccessType.FIELD)
public class ComplaintTrackingRequest {

    @XmlElement(name = "complaintId")
    private String complaintId;
}
