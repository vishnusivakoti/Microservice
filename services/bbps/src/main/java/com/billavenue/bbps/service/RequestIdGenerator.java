package com.billavenue.bbps.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Unique 35-character BillAvenue Request ID — byte-compatible with the legacy
 * generator and the spec (BBPS v2.8.5 p7): 27 random alphanumeric chars
 * (A-Z, 0-9) followed by {@code YDDDhhmm} (Y = last year digit, DDD = day of
 * year, hh = 24h hour, mm = minute).
 */
@Service
public class RequestIdGenerator {

    private static final Logger log = LoggerFactory.getLogger(RequestIdGenerator.class);

    private static final String ALPHANUMERIC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Generates a unique 35-character request ID.
     *
     * @return 35-character request ID
     */
    public String generate() {
        String randomPart = generateRandomString(27);

        LocalDateTime now = LocalDateTime.now();

        String year = String.valueOf(now.getYear() % 10);
        String dayOfYear = String.format("%03d", now.getDayOfYear());
        String hour = String.format("%02d", now.getHour());
        String minute = String.format("%02d", now.getMinute());

        String requestId = randomPart + year + dayOfYear + hour + minute;

        log.debug("Generated Request ID: {} (Length: {})", requestId, requestId.length());

        return requestId;
    }

    private static String generateRandomString(final int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALPHANUMERIC.charAt(RANDOM.nextInt(ALPHANUMERIC.length())));
        }
        return sb.toString();
    }
}
