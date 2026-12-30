package com.billavenue.bbps.dto;

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import lombok.Data;

/**
 * {@code depositDetailsRequest} — Deposit Enquiry API request (doc BBPS
 * v2.8.5 3766–3861; there is <b>no legacy implementation</b> — grep found
 * zero {@code enquireDeposit} code in BBPS_UPDATED — so the doc is the sole
 * reference and this route is additive).
 *
 * <p>Doc sample (3776–3786): {@code fromDate, toDate, transType, agents}.
 * The element table (3796–3800) additionally documents optional
 * {@code transactionId} (12 or 20 chars) and {@code requestId} (35 chars) —
 * both placed first in {@code propOrder} per the table, so a sample-style
 * request (both null → omitted) still marshals byte-exact.</p>
 *
 * <p><b>Shape duality (doc itself does this)</b>: XML nests the agent list
 * ({@code <agents><agentId>…</agentId></agents>}, 3781–3785) while the JSON
 * sample (3911–3918) uses a bare array {@code "agents": []} —
 * {@code @XmlElementWrapper} + {@code List<String>} satisfies both: JAXB
 * emits the wrapper, Jackson (raw mapper, no JAXB introspector) sees a plain
 * array.</p>
 *
 * <p>No local validation — CU enforces (doc 3822: transType DR/CR,
 * 3829–3861: date formats/conditionality).</p>
 */
@Data
@XmlRootElement(name = "depositDetailsRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"transactionId", "requestId", "fromDate", "toDate", "transType", "agents"})
public class DepositEnquiryRequest {

    /** Optional unique transaction id — 12 or 20 alphanumeric chars (doc 3796–3799). */
    @XmlElement(name = "transactionId")
    private String transactionId;

    /** Optional request id — exactly 35 alphanumeric chars (doc 3800). */
    @XmlElement(name = "requestId")
    private String requestId;

    /** Start date — {@code yyyy-MM-dd} or {@code yyyy-MM-dd HH:mm:ss} (doc 3829–3845). */
    @XmlElement(name = "fromDate")
    private String fromDate;

    /** End date — same formats as fromDate (doc 3846–3861; table mislabels the tag {@code <fromDate>}, gap reported). */
    @XmlElement(name = "toDate")
    private String toDate;

    /** Transaction type — DR or CR (doc 3822). */
    @XmlElement(name = "transType")
    private String transType;

    /** 0..n agent ids (doc 3801: "Can contain 0 or more Agents"). */
    @XmlElementWrapper(name = "agents")
    @XmlElement(name = "agentId")
    private List<String> agents;
}
