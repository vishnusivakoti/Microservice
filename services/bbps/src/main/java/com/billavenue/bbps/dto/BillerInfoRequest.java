package com.billavenue.bbps.dto;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * MDM biller-info request — legacy-identical XML shape:
 * {@code <billerInfoRequest><billerId>…</billerId></billerInfoRequest>}
 * (spec BBPS v2.8.5 p11; 1–2000 ids allowed upstream, legacy sends one).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@XmlRootElement(name = "billerInfoRequest")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillerInfoRequest {

    @XmlElement(name = "billerId")
    private String billerId;
}
