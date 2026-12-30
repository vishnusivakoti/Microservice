package com.billavenue.bbps.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Timeout contract: connect 60 s (legacy value), read 300 s (spec-mandated
 * 300 s ±15 s — approved 🔧 deviation from the legacy 120 s). nginx
 * edge.conf allows 310 s upstream.
 */
@SpringBootTest
class RestTemplateConfigTest {

    @Autowired
    private RestTemplate restTemplate;

    @Test
    void restTemplate_hasSpecTimeouts() throws Exception {
        SimpleClientHttpRequestFactory factory =
                (SimpleClientHttpRequestFactory) restTemplate.getRequestFactory();

        // Spring 6.1 exposes no getters — read the private fields reflectively.
        java.lang.reflect.Field connect = SimpleClientHttpRequestFactory.class
                .getDeclaredField("connectTimeout");
        connect.setAccessible(true);
        java.lang.reflect.Field read = SimpleClientHttpRequestFactory.class
                .getDeclaredField("readTimeout");
        read.setAccessible(true);

        assertEquals(60_000, connect.getInt(factory), "connect timeout = legacy 60 s");
        assertEquals(300_000, read.getInt(factory), "read timeout = spec 300 s");
    }
}
