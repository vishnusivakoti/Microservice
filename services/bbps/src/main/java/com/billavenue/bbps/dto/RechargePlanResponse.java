package com.billavenue.bbps.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

/**
 * Recharge Plan response (doc 3.6) — 1:1 port of legacy
 * {@code RechargePlanResponse}. Plan amounts are INR strings (doc 3: the
 * same values must be parsed into paise before invoking Bill Payment).
 */
@Data
public class RechargePlanResponse {

    private String responseCode;
    private String responseReason;
    private RechargePlan rechargePlan;
    private ErrorInfo errorInfo;

    @Data
    public static class ErrorInfo {
        private List<ErrorDetail> error;
    }

    @Data
    public static class ErrorDetail {
        private String errorCode;
        private String errorMessage;
    }

    @Data
    public static class RechargePlan {
        private List<PlanDetail> rechargePlansDetails;
    }

    @Data
    public static class PlanDetail {

        // Doc gap (pinned in PrepaidByteCompatTest): the doc's JSON sample 3.6
        // shows PascalCase keys ("Amount","Description",…) while its XML sample
        // 3.3 and legacy use lowercase. Accept BOTH (superset — REMITTER_NAME
        // precedent); serialization stays lowercase (legacy/JSON-camelCase).
        @JsonProperty("amount")
        @com.fasterxml.jackson.annotation.JsonAlias("Amount")
        private String amount;

        @JsonProperty("description")
        @com.fasterxml.jackson.annotation.JsonAlias("Description")
        private String description;

        @JsonProperty("locationName")
        @com.fasterxml.jackson.annotation.JsonAlias("LocationName")
        private String locationName;

        @JsonProperty("planName")
        @com.fasterxml.jackson.annotation.JsonAlias("PlanName")
        private String planName;

        @JsonProperty("serviceProviderName")
        @com.fasterxml.jackson.annotation.JsonAlias("ServiceProviderName")
        private String serviceProviderName;

        @JsonProperty("talktime")
        @com.fasterxml.jackson.annotation.JsonAlias("Talktime")
        private String talktime;

        @JsonProperty("validity")
        @com.fasterxml.jackson.annotation.JsonAlias("Validity")
        private String validity;
    }
}
