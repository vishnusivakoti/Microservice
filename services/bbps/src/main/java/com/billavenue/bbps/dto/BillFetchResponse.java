package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code billFetchResponse} — 1:1 port of the legacy DTO. Field declaration
 * order is the contract twice over: JAXB (un)marshalling by name is
 * order-independent, but Jackson serializes in declaration order, so the JSON
 * key order {@code responseCode,requestId,inputParams,billerResponse,
 * additionalInfo,errorInfo} is byte-identical to the live legacy bodies
 * (captured 2026-12-27, see BillFetchByteCompatTest fixtures).
 *
 * <p>The upstream XML never carries {@code requestId} — the service sets it
 * from the locally generated 35-char id after parsing (legacy behavior).</p>
 */
@Data
@XmlRootElement(name = "billFetchResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class BillFetchResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "requestId")
    private String requestId;

    @XmlElement(name = "inputParams")
    private InputParams inputParams;

    @XmlElement(name = "billerResponse")
    private BillerResponse billerResponse;

    @XmlElement(name = "additionalInfo")
    private AdditionalInfo additionalInfo;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** Error block — legacy nested class name and element names preserved. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {

        @XmlElement(name = "error")
        private List<Error> error;
    }

    /** One error entry ({@code errorCode}/{@code errorMessage}). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {

        @XmlElement(name = "errorCode")
        private String errorCode;

        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }

    /** Echo of the submitted input parameters. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class InputParams {

        @XmlElement(name = "input")
        private List<Input> input;
    }

    /** One echoed input parameter. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Input {

        @XmlElement(name = "paramName")
        private String paramName;

        @XmlElement(name = "paramValue")
        private String paramValue;
    }

    /**
     * Bill payload — declaration order (amountOptions, billAmount, billDate,
     * billNumber, billPeriod, customerName, dueDate) mirrors the legacy DTO so
     * Jackson emits the same key order.
     */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class BillerResponse {

        @XmlElement(name = "amountOptions")
        private AmountOptions amountOptions;

        @XmlElement(name = "billAmount")
        private String billAmount;

        @XmlElement(name = "billDate")
        private String billDate;

        @XmlElement(name = "billNumber")
        private String billNumber;

        @XmlElement(name = "billPeriod")
        private String billPeriod;

        @XmlElement(name = "customerName")
        private String customerName;

        @XmlElement(name = "dueDate")
        private String dueDate;
    }

    /** Plan/amount options wrapper ({@code <option>} list). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AmountOptions {

        @XmlElement(name = "option")
        private List<Option> option;
    }

    /** One amount option. */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Option {

        @XmlElement(name = "amountName")
        private String amountName;

        @XmlElement(name = "amountValue")
        private String amountValue;
    }

    /** Additional information wrapper ({@code <info>} list). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class AdditionalInfo {

        @XmlElement(name = "info")
        private List<Info> info;
    }

    /** One additional-info entry (legacy element name {@code infoValue}). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Info {

        @XmlElement(name = "infoName")
        private String infoName;

        @XmlElement(name = "infoValue")
        private String infoValue;
    }
}
