package com.billavenue.bbps.dto;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Row shape of {@code GET /api/v2/billavenue/transactions} — 1:1 port of the
 * legacy DTO (field order = JSON key order: id, createdAt, billerName,
 * consumerNumber, txnRefId, requestId, respAmount, paymentMode, responseCode,
 * responseReason; {@code createdAt} serializes as the legacy array timestamp
 * via the raw ObjectMapper + JavaTimeModule, see JacksonConfig).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransactionDTO {
    private Long id;
    private LocalDateTime createdAt;
    private String billerName;
    private String consumerNumber;
    private String txnRefId;
    private String requestId;
    private String respAmount;
    private String paymentMode;
    private String responseCode;
    private String responseReason;
}
