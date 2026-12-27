package in.vitasyn.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TokenServiceTest {
    private TokenService tokens;

    @BeforeEach
    void setUp() {
        String secret = "test-only-secret-with-at-least-32-bytes";
        AppProperties properties = new AppProperties();
        properties.getSecurity().setJwtSecret(secret);
        properties.getSecurity().setJwtTtl(Duration.ofHours(2));
        tokens = new TokenService(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"),
                properties);
    }

    @Test
    void issuesAndValidatesUserSessionTokens() {
        String token = tokens.issue("user-123", "user@example.com");

        assertEquals("user-123", tokens.requireUserId("Bearer " + token));
        assertEquals("user-123", tokens.requireAccessSession("Bearer " + token).userId());
        org.junit.jupiter.api.Assertions.assertTrue(
                tokens.requireAccessSession("Bearer " + token).sessionId().length() > 0);
    }

    @Test
    void rejectsTamperedAndMissingSessionTokens() {
        String token = tokens.issue("user-123", "user@example.com");

        assertThrows(ApiException.class, () -> tokens.requireUserId("Bearer " + token + "x"));
        assertThrows(ApiException.class, () -> tokens.requireUserId(null));
    }

    @Test
    void hairVerificationAttestationIsSignedAndPurposeScoped() {
        String attestation = tokens.issueHairVerification("user-123", 4, "Visible stage estimate");

        Map<String, Object> verified = tokens.requireHairVerification(attestation, "user-123");
        assertEquals(4, verified.get("hairStage"));
        assertEquals("Visible stage estimate", verified.get("description"));
        assertThrows(ApiException.class, () -> tokens.requireHairVerification(
                tokens.issue("user-123", "user@example.com"), "user-123"));
        assertThrows(ApiException.class, () -> tokens.requireHairVerification(attestation, "another-user"));
    }
}
