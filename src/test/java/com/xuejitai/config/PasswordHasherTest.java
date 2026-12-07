package com.xuejitai.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void hashedPasswordVerifiesAndWrongOneFails() {
        String stored = hasher.hash("123456");
        assertTrue(stored.startsWith("pbkdf2$"));
        assertFalse(stored.contains("123456"));
        assertTrue(hasher.matches("123456", stored));
        assertFalse(hasher.matches("123457", stored));
        assertFalse(hasher.isLegacy(stored));
    }

    @Test
    void sameInputGetsDifferentSalt() {
        assertNotEquals(hasher.hash("123456"), hasher.hash("123456"));
    }

    @Test
    void legacyPlaintextStillMatchesAndIsFlaggedForUpgrade() {
        assertTrue(hasher.isLegacy("123456"));
        assertTrue(hasher.matches("123456", "123456"));
        assertFalse(hasher.matches("654321", "123456"));
    }

    @Test
    void malformedStoredValueNeverMatches() {
        assertFalse(hasher.matches("x", "pbkdf2$abc"));
        assertFalse(hasher.matches("x", "pbkdf2$notanumber$!!!$!!!"));
        assertFalse(hasher.matches(null, hasher.hash("x")));
        assertFalse(hasher.matches("x", null));
    }
}
