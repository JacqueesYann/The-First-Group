package com.xuejitai.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TokenServiceTest {

    private TokenService service(String secret, boolean requireSecret) {
        TokenService s = new TokenService();
        ReflectionTestUtils.setField(s, "secret", secret);
        ReflectionTestUtils.setField(s, "ttlHours", 12);
        ReflectionTestUtils.setField(s, "requireSecret", requireSecret);
        return s;
    }

    @Test
    void prodRefusesTheDemoSecret() {
        assertThrows(IllegalStateException.class, () -> service("xuejitai-demo-secret-2026", true).checkSecret());
    }

    @Test
    void demoSecretOnlyWarnsOutsideProd() {
        assertDoesNotThrow(() -> service("xuejitai-demo-secret-2026", false).checkSecret());
    }

    @Test
    void realSecretIsAcceptedInProd() {
        assertThrows(IllegalStateException.class, () -> service("short-secret", true).checkSecret());
        assertDoesNotThrow(() -> service("test-only-value-longer-than-thirty-two-bytes", true).checkSecret());
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = service("secret-a", false).issue("T0012", "teacher", 0);
        assertEquals("T0012", service("secret-a", false).verify(token)[0]);
        assertNull(service("secret-b", false).verify(token));
    }

    @Test
    void tokenCarriesTheAccountVersion() {
        TokenService s = service("secret-a", false);
        assertEquals(3, TokenService.tokenVersionOf(s.verify(s.issue("T0012", "teacher", 3))));
        assertEquals(0, TokenService.tokenVersionOf(new String[]{"T0012", "teacher", "9999999999999"}));
    }
}
