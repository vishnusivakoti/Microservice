package com.billavenue.bbps.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Contract tests for the 35-character BillAvenue request id
 * ({@code 27 random [A-Z0-9] + YDDDhhmm}, spec BBPS v2.8.5 p7).
 */
class RequestIdGeneratorTest {

    private final RequestIdGenerator generator = new RequestIdGenerator();

    private static final Pattern SHAPE = Pattern.compile("[A-Z0-9]{27}\\d{8}");

    private static String expectedSuffix(final LocalDateTime now) {
        return String.valueOf(now.getYear() % 10)
                + String.format("%03d", now.getDayOfYear())
                + String.format("%02d", now.getHour())
                + String.format("%02d", now.getMinute());
    }

    @Test
    void generate_is35CharsOfUppercaseAlphanumericEndingInTimestamp() {
        String id = generator.generate();
        assertEquals(35, id.length(), "request id must be 35 chars, got " + id.length());
        assertTrue(SHAPE.matcher(id).matches(),
                "shape must be 27x[A-Z0-9] + 8 digits (YDDDhhmm), got: " + id);
    }

    @Test
    void generate_suffixMatchesNowWithinMinuteBoundary() {
        String before = expectedSuffix(LocalDateTime.now());
        String id = generator.generate();
        String after = expectedSuffix(LocalDateTime.now());

        String suffix = id.substring(27);
        assertTrue(suffix.equals(before) || suffix.equals(after),
                "suffix " + suffix + " must match " + before + " or " + after);
    }

    @Test
    void generate_200IdsAreAllUnique() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            ids.add(generator.generate());
        }
        assertEquals(200, ids.size(), "request ids must be unique");
    }

    @Test
    void generate_randomPartIsUppercaseAlphanumericOnly() {
        String id = generator.generate();
        String randomPart = id.substring(0, 27);
        assertTrue(randomPart.matches("[A-Z0-9]+"),
                "random part must be A-Z0-9, got: " + randomPart);
    }
}
