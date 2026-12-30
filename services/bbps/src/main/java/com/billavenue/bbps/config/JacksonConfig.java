package com.billavenue.bbps.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Replicates the legacy service's Jackson setup <b>exactly</b>.
 *
 * <p>Byte-compat pin (verified live 2026-12-26): the legacy app exposes a raw
 * {@code new ObjectMapper()} with only {@link JavaTimeModule} registered, so
 * {@code WRITE_DATES_AS_TIMESTAMPS} stays enabled and {@code LocalDateTime}
 * serializes as an array, e.g. {@code "createdAt":[2026,10,27,15,28,30,243553000]}.
 * Spring Boot's auto-configured mapper (which writes ISO-8601 strings) would break
 * the frontend — do <b>not</b> remove this bean or "modernize" it without an
 * explicit, tested contract change.</p>
 */
@Configuration
public class JacksonConfig {

    /**
     * Legacy-identical primary ObjectMapper.
     *
     * @return mapper with JavaTimeModule registered and timestamp arrays enabled
     */
    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        return mapper;
    }
}
