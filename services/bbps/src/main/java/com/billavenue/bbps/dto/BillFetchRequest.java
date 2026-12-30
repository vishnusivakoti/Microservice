package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code billFetchRequest} — 1:1 port of the legacy DTO (field names, nested
 * classes and <b>declaration order</b> are the wire contract: JAXB marshals in
 * field order, and the legacy outbound XML was captured byte-exact from the
 * running service's log 2026-12-27).
 *
 * <p>No bean validation on purpose: the legacy request is validated by the
 * BillAvenue CU (empirically: E001/E002/E011/E136/UM001), and adding
 * {@code @NotBlank} etc. would 400 requests the CU answers with a proper
 * document error (compat-first).</p>
 */
@Data
@XmlRootElement(name = "billFetchRequest")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillFetchRequest {

    @XmlElement(name = "agentId")
    private String agentId;

    @XmlElement(name = "agentDeviceInfo")
    private AgentDeviceInfo agentDeviceInfo;

    @XmlElement(name = "customerInfo")
    private CustomerInfo customerInfo;

    @XmlElement(name = "billerId")
    private String billerId;

    @XmlElement(name = "inputParams")
    private InputParams inputParams;

    /**
     * Device block — element order ip, initChannel, mac, imei, os, app matches
     * the legacy marshalled XML exactly (null elements are omitted by JAXB).
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AgentDeviceInfo {

        @XmlElement(name = "ip")
        private String ip;

        @XmlElement(name = "initChannel")
        private String initChannel;

        @XmlElement(name = "mac")
        private String mac;

        @XmlElement(name = "imei")
        private String imei;

        @XmlElement(name = "os")
        private String os;

        @XmlElement(name = "app")
        private String app;
    }

    /**
     * Customer block — element order customerMobile, customerEmail,
     * customerAdhaar, customerPan matches the legacy marshalled XML (empty
     * strings are emitted as {@code <customerAdhaar></customerAdhaar>}, nulls
     * are omitted — both verified against captured legacy output).
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class CustomerInfo {

        @XmlElement(name = "customerMobile")
        private String customerMobile;

        @XmlElement(name = "customerEmail")
        private String customerEmail;

        @XmlElement(name = "customerAdhaar")
        private String customerAdhaar;

        @XmlElement(name = "customerPan")
        private String customerPan;
    }

    /** Input parameter wrapper — {@code null} input list is omitted. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class InputParams {

        @XmlElement(name = "input")
        private List<Input> input;
    }

    /** One biller input parameter. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Input {

        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }
}
