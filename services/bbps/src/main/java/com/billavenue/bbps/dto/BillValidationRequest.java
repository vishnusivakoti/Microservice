package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import lombok.Data;

/**
 * {@code billValidationRequest} — 1:1 port of the legacy DTO (field names,
 * nested types and <b>{@code @XmlType(propOrder)}</b> are the wire contract;
 * legacy declared {@code propOrder = {agentId, billerId, inputParams}}).
 * Doc BBPS v2.8.5 3078–3120: agentId (Mandatory), billerId (Mandatory),
 * inputParams/input/paramName/paramValue (all Mandatory).
 *
 * <p>No local validation — the CU enforces the doc rules (error codes
 * VE001–VE013, doc 3182–3194).</p>
 */
@Data
@XmlRootElement(name = "billValidationRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"agentId", "billerId", "inputParams"})
public class BillValidationRequest {

    @XmlElement(name = "agentId")
    private String agentId;

    @XmlElement(name = "billerId")
    private String billerId;

    @XmlElement(name = "inputParams")
    private InputParams inputParams;

    /** Customer input set (doc 3083–3110). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class InputParams {

        @XmlElement(name = "input")
        private List<Input> input;
    }

    /** One {@code paramName}/{@code paramValue} pair. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Input {

        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }
}
