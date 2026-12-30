package com.billavenue.bbps.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Shared {@link RestTemplate} for BillAvenue calls.
 *
 * <p>Timeouts: connect 60 s (legacy value) / read <b>300 s</b> — the approved
 * 🔧 deviation from the legacy 120 s read timeout (BillAvenue spec: 300 s ±15 s
 * per API; nginx edge.conf allows 310 s). See DESIGN-LOCK §4.</p>
 */
@Configuration
public class RestTemplateConfig {

    /** Connect timeout: legacy value. */
    static final int CONNECT_TIMEOUT_MS = 60_000;

    /** Read timeout: spec-mandated 300 s (legacy was 120 s — approved deviation). */
    static final int READ_TIMEOUT_MS = 300_000;

    /**
     * Builds the RestTemplate used for every BillAvenue upstream call.
     *
     * @return rest template with spec-compliant timeouts
     */
    @Bean
    public RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(READ_TIMEOUT_MS);
        return new RestTemplate(factory);
    }
}
