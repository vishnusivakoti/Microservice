package com.billavenue.bbps.service;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Remembers the envelope {@code requestId} of the last <b>successful</b> bill
 * validation per {@code (agentId, billerId, inputParams)} so that
 * {@code /bill-payment} can reuse it as the payment requestId.
 *
 * <p>The CU links a validation to the following payment <b>by requestId</b> -
 * live-proven 2026-12-28 (UAT): paying a validation-MANDATORY biller with a
 * fresh id -&gt; {@code E136 "Bill Validation not been called or validation
 * failure"}; paying with the validation's own envelope id -&gt; accepted
 * ({@code 999 Awaited}, txnRefId issued, no E204 duplicate). This is the same
 * idea as the fetch-&gt;payment requestId reuse (doc BBPS v2.8.5 line 1552),
 * but the validation response carries no id for the client to echo, so the
 * link must live server-side.</p>
 *
 * <p>In-memory only (single JVM, one jar per host): a service restart simply
 * means a fresh validation is required before paying - same UX as a session
 * expiry. Entries expire after 15 minutes (validation-&gt;payment happens
 * within one user session).</p>
 */
@Service
public class ValidationLinkStore {

    private static final Logger log = LoggerFactory.getLogger(ValidationLinkStore.class);

    /** How long a validation-&gt;payment link stays valid. */
    static final long TTL_MILLIS = 15 * 60 * 1000L;

    /** Shed-everything ceiling - revalidating is cheap, unbounded memory is not. */
    private static final int MAX_ENTRIES = 1000;

    private record Entry(String requestId, long expiresAt) {
    }

    private final long ttlMillis;
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    /** Spring constructor - default TTL. */
    public ValidationLinkStore() {
        this(TTL_MILLIS);
    }

    /** Test-visible TTL override. */
    ValidationLinkStore(final long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    /**
     * Remembers the validation requestId for the given context.
     *
     * @param agentId              agent id used in the validation call
     * @param billerId             biller validated
     * @param inputParamsSignature {@link #signature} of the validation inputs
     * @param requestId            envelope requestId the validation was sent with
     */
    public void remember(final String agentId, final String billerId,
                         final String inputParamsSignature, final String requestId) {
        final String key = key(agentId, billerId, inputParamsSignature);
        entries.entrySet().removeIf(
                e -> System.currentTimeMillis() > e.getValue().expiresAt());
        if (entries.size() >= MAX_ENTRIES) {
            entries.clear();
        }
        entries.put(key, new Entry(requestId, System.currentTimeMillis() + ttlMillis));
        log.info("Validation link stored: billerId={} requestId={}", billerId, requestId);
    }

    /**
     * @return the remembered validation requestId, or {@code null} when none
     *         exists or it has expired
     */
    public String find(final String agentId, final String billerId,
                       final String inputParamsSignature) {
        final String key = key(agentId, billerId, inputParamsSignature);
        final Entry entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (System.currentTimeMillis() > entry.expiresAt()) {
            entries.remove(key);
            return null;
        }
        return entry.requestId();
    }

    /**
     * Canonical {@code name=value&...} signature of an input-parameter list -
     * the SAME inputs must have been validated and paid (the CU matches on
     * them too), order-preserving as sent.
     *
     * @param inputs  nested {@code input} list (any DTO shape) or {@code null}
     * @param nameFn  param-name accessor
     * @param valueFn param-value accessor
     * @param <T>     input element type
     * @return signature string ({@code ""} for a missing list)
     */
    public static <T> String signature(final List<T> inputs,
                                       final Function<T, String> nameFn,
                                       final Function<T, String> valueFn) {
        if (inputs == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        for (final T input : inputs) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(nameFn.apply(input)).append('=').append(valueFn.apply(input));
        }
        return sb.toString();
    }

    private String key(final String agentId, final String billerId,
                       final String inputParamsSignature) {
        return agentId + (char) 1 + billerId + (char) 1 + inputParamsSignature;
    }
}
