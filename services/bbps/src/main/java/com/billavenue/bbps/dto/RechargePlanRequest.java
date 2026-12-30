package com.billavenue.bbps.dto;

import lombok.Data;

/**
 * Recharge Plan request (doc Prepaid Recharge v2.4.1 3.5 JSON sample) —
 * 1:1 port of legacy {@code RechargePlanRequest}. Note the doc's XML sample
 * (3.2) is malformed (a stray {@code <billerId>} wrapping {@code <circle>});
 * the clean JSON shape is what legacy sends.
 */
@Data
public class RechargePlanRequest {
    private String billerId;
    private String circle;
}
