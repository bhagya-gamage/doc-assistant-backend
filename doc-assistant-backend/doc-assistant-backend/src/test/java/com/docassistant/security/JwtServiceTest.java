package com.docassistant.security;

import com.docassistant.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static JwtService service(String secret) {
        return new JwtService(new AppProperties(new AppProperties.Jwt(secret, 60), null, null, null, null, null, null));
    }

    @Test
    void tokenRoundTripReturnsTheUserId() {
        JwtService jwt = service("a".repeat(40));
        UUID id = UUID.randomUUID();
        assertEquals(id, jwt.parseUserId(jwt.generate(id, "me@test.com")).orElseThrow());
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = service("a".repeat(40)).generate(UUID.randomUUID(), "me@test.com");
        assertTrue(service("b".repeat(40)).parseUserId(token).isEmpty());
    }

    @Test
    void garbageIsRejected() {
        assertTrue(service("a".repeat(40)).parseUserId("not-a-jwt").isEmpty());
    }

    @Test
    void shortSecretIsRefused() {
        assertThrows(IllegalStateException.class, () -> service("too-short"));
    }
}
