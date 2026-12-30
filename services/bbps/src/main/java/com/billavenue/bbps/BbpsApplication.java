package com.billavenue.bbps;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * BBPS microservice entry point.
 *
 * <p>Rewrite of the legacy {@code billavenue-integration} monolith. The API surface
 * (routes, envelope, JWT scheme) is byte-compatible with the legacy service so the
 * existing frontend keeps working unchanged — see {@code BEHAVIOR-MAP.md} and
 * {@code DESIGN-LOCK.md} in the project root.</p>
 */
@SpringBootApplication
public class BbpsApplication {

    /**
     * Starts the BBPS service.
     *
     * @param args command line arguments
     */
    public static void main(final String[] args) {
        SpringApplication.run(BbpsApplication.class, args);
    }
}
