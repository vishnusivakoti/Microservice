package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code planDetailsRequest} — 1:1 port of the legacy DTO. Single element
 * {@code billerId}, repeated once per biller (doc BBPS v2.8.5 3287–3292;
 * request table 3521–3524: "BillerId — Yes — Can be multiple ids").
 *
 * <p>JSON body is the flat {@code {"billerId":[...]}} form (doc 3340–3346);
 * the doc's alternate wrapped failure sample (3487–3492) is not what the
 * legacy DTO accepts — legacy parity kept.</p>
 */
@Data
@XmlRootElement(name = "planDetailsRequest")
@XmlAccessorType(XmlAccessType.FIELD)
public class PlanPullRequest {

    @XmlElement(name = "billerId")
    private List<String> billerId;
}
