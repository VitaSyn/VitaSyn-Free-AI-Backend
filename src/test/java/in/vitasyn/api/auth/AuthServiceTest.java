package in.vitasyn.api.auth;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.data.DatabaseStore;
import in.vitasyn.api.data.DatabaseStore.Challenge;
import in.vitasyn.api.security.TokenService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;

class AuthServiceTest {
    @Test
    void resetOtpVerificationKeepsChallengeUntilPasswordIsChanged() throws Exception {
        String secret = "test-only-secret-with-at-least-32-bytes";
        String email = "person@example.com";
        String code = "123456";
        UUID challengeId = UUID.randomUUID();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] codeHash = mac.doFinal(code.getBytes(StandardCharsets.UTF_8));

        DatabaseStore store = mock(DatabaseStore.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AppProperties properties = new AppProperties();
        properties.getSecurity().setJwtSecret(secret);
        TokenService tokens = new TokenService(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"),
                properties);
        AuthService service = new AuthService(
                store, tokens, mock(OtpDelivery.class), encoder, properties, RestClient.builder());
        when(store.findChallenge(email, "password_reset"))
                .thenReturn(new Challenge(challengeId, codeHash, Instant.now().plusSeconds(60), 0));

        Map<String, Object> verified = service.verifyResetOtp(Map.of("email", email, "otp", code));

        assertTrue(Boolean.TRUE.equals(verified.get("success")));
        verify(store, never()).deleteChallenge(challengeId);

        Map<String, Object> user = Map.of("user_id", "user-123");
        when(store.findUserByEmail(email)).thenReturn(user);
        when(encoder.encode("VerySecure!Pass123")).thenReturn("bcrypt-hash");

        service.resetPassword(Map.of(
                "email", email,
                "otp", code,
                "newPassword", "VerySecure!Pass123",
                "confirmPassword", "VerySecure!Pass123"));

        verify(store).deleteChallenge(challengeId);
        verify(store).updatePassword("user-123", "bcrypt-hash");
    }
}
