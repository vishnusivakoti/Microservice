package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Data;

/**
 * {@code DepositEnquiryResponse} — Deposit Enquiry API response (doc BBPS
 * v2.8.5 3862–3926; no legacy implementation — doc is the sole reference).
 * <b>Declaration order = JSON key order</b> (raw ObjectMapper, no
 * {@code @JsonProperty}).
 *
 * <p>Doc quirks pinned (reported as gaps):</p>
 *
 * <ul>
 *   <li>root element is capital-D {@code DepositEnquiryResponse} (3864) —
 *       unique among BillAvenue roots, kept verbatim;</li>
 *   <li>the negative sample (3902) opens {@code <ErrorMessage>} but closes
 *       {@code </errorMessage>} — literally <b>unparseable XML</b>; mapped as
 *       {@code errorMessage} (consistent with every other BillAvenue error
 *       block, e.g. P004 at 3482);</li>
 *   <li>the JSON response sample (3920–3926) omits {@code responseCode} even
 *       though the XML sample carries it — the field is kept (XML contract),
 *       so our JSON includes it: doc-JSON-vs-XML gap pinned by test;</li>
 *   <li>the transaction list uses {@code @XmlElementWrapper} so XML gets
 *       {@code <transaction><entry>…} (3869–3886) while JSON gets the bare
 *       array {@code "transaction": [...]} the doc JSON sample shows (3925).</li>
 * </ul>
 *
 * <p>Doc samples: success 3863–3887, failure (AE001) 3895–3905.</p>
 */
@Data
@XmlRootElement(name = "DepositEnquiryResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class DepositEnquiryResponse {

    @XmlElement(name = "responseCode")
    private String responseCode;

    @XmlElement(name = "instituteId")
    private String instituteId;

    @XmlElement(name = "currentBalance")
    private String currentBalance;

    @XmlElement(name = "currency")
    private String currency;

    @XmlElementWrapper(name = "transaction")
    @XmlElement(name = "entry")
    private List<Entry> transaction;

    @XmlElement(name = "errorInfo")
    private ErrorInfo errorInfo;

    /** One deposit ledger row (doc 3870–3885). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Entry {

        @XmlElement(name = "agentId")
        private String agentId;

        @XmlElement(name = "transactionId")
        private String transactionId;

        @XmlElement(name = "requestId")
        private String requestId;

        /** Decimal string, e.g. {@code "1160.00"} — kept as String to preserve scale. */
        @XmlElement(name = "amount")
        private String amount;

        @XmlElement(name = "transType")
        private String transType;

        /** {@code "2017-04-12 12:35:30"} (doc 3876). */
        @XmlElement(name = "datetime")
        private String datetime;
    }

    /** Error block (doc 3899–3904). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class ErrorInfo {

        @XmlElement(name = "error")
        private List<Error> error;
    }

    /** One error entry — e.g. {@code AE001 Processing error - Invalid Data. } (doc 3901–3902). */
    @Data
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Error {

        @XmlElement(name = "errorCode")
        private String errorCode;

        /** doc 3902 opens {@code <ErrorMessage>} and closes {@code </errorMessage>} — lowercase mapped (gap). */
        @XmlElement(name = "errorMessage")
        private String errorMessage;
    }
}
