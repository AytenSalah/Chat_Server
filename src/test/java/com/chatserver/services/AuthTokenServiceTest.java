package com.chatserver.services;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthTokenServiceTest {

    private final AuthTokenService service = new AuthTokenService("test-secret");

    @Test
    void issuesAndVerifiesTokenAndRejectsTampering() {
        String token = service.issueToken(42);
        assertEquals(42L, service.verifyToken(token));
        assertNull(service.verifyToken(token + "x"));
    }

    @Test
    void hashesAndVerifiesPasswordIncludingLegacyPlaintext() {
        String hash = service.hashPassword("secret");
        assertTrue(service.verifyPassword("secret", hash));
        assertFalse(service.verifyPassword("wrong", hash));
        assertTrue(service.verifyPassword("legacy", "legacy"));
    }
}
