package com.billavenue.bbps.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

/**
 * Prepaid MNP check request (doc Prepaid Recharge v2.4.1 2.5 JSON sample) —
 * 1:1 port of legacy {@code MnpRequest}: the wire uses the capitalized
 * {@code CorporateNo}/{@code MobileNo}/{@code SystemReferenceNo}/{@code APIChecksum}
 * keys (NOT the XML sample's {@code agentId}/{@code mobileNo}).
 */
@Data
public class MnpRequest {

    @JsonProperty("CorporateNo")
    private String CorporateNo;

    @JsonProperty("MobileNo")
    private String MobileNo;

    @JsonProperty("SystemReferenceNo")
    private String SystemReferenceNo;

    @JsonProperty("APIChecksum")
    private String APIChecksum;
}
