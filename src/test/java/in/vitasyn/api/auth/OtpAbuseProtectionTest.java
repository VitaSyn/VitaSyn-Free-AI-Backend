package in.vitasyn.api.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.error.ApiException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;

class OtpAbuseProtectionTest {
    private static final String CLIENT_ADDRESS = "203.0.113.15";

    @Test
    void thirdAllowedSendStartsAlignedTwentyFourHourBlock() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        doReturn(3L).when(redis).execute(
                any(DefaultRedisScript.class), anyList(), any(Object[].class));
        OtpAbuseProtection protection = new OtpAbuseProtection(redis, properties());

        assertEquals(3, protection.recordSend(CLIENT_ADDRESS));

        org.mockito.ArgumentCaptor<DefaultRedisScript<Long>> script =
                org.mockito.ArgumentCaptor.forClass(DefaultRedisScript.class);
        org.mockito.ArgumentCaptor<List<String>> keys =
                org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.ArgumentCaptor<Object[]> arguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(redis).execute(script.capture(), keys.capture(), arguments.capture());
        assertTrue(script.getValue().getScriptAsString().contains("if count == 3"));
        assertTrue(script.getValue().getScriptAsString().contains("redis.call('EXPIRE', KEYS[1], ARGV[2])"));
        assertEquals("86400", arguments.getValue()[0]);
        assertEquals("86400", arguments.getValue()[1]);
        assertFalse(keys.getValue().stream().anyMatch(key -> key.contains(CLIENT_ADDRESS)));
        assertEquals(
                keys.getValue().get(0).substring(keys.getValue().get(0).indexOf('{')),
                keys.getValue().get(1).substring(keys.getValue().get(1).indexOf('{')));
    }

    @Test
    void fifthFailureReturnsOneHourRetryAfter() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        doReturn(-3600L).when(redis).execute(
                any(DefaultRedisScript.class), anyList(), any(Object[].class));
        when(redis.getExpire(any(String.class), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS)))
                .thenReturn(3600L);
        OtpAbuseProtection protection = new OtpAbuseProtection(redis, properties());

        ApiException exception = assertThrows(
                ApiException.class, () -> protection.recordFailedVerification(CLIENT_ADDRESS));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatus());
        assertEquals("OTP_IP_LOCKED", exception.getCode());
        assertEquals(3600L, exception.getRetryAfterSeconds());
        org.mockito.ArgumentCaptor<DefaultRedisScript<Long>> script =
                org.mockito.ArgumentCaptor.forClass(DefaultRedisScript.class);
        org.mockito.ArgumentCaptor<Object[]> arguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(redis).execute(script.capture(), anyList(), arguments.capture());
        assertTrue(script.getValue().getScriptAsString().contains("count >= tonumber(ARGV[3])"));
        assertEquals("3600", arguments.getValue()[0]);
        assertEquals("3600", arguments.getValue()[1]);
        assertEquals("5", arguments.getValue()[2]);
        ApiException locked = assertThrows(
                ApiException.class, () -> protection.assertVerificationAllowed(CLIENT_ADDRESS));
        assertEquals("OTP_IP_LOCKED", locked.getCode());
        org.mockito.ArgumentCaptor<List<String>> keys =
                org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.ArgumentCaptor<String> lockKey =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(redis).execute(any(DefaultRedisScript.class), keys.capture(), any(Object[].class));
        verify(redis).getExpire(lockKey.capture(), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS));
        assertEquals(keys.getValue().get(1), lockKey.getValue());
    }

    @Test
    void statusReportsRemainingResendsAfterInitialSendAndOneResend() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.getExpire(any(String.class), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS)))
                .thenReturn(-2L);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(any(String.class))).thenReturn("2");
        OtpAbuseProtection protection = new OtpAbuseProtection(redis, properties());

        OtpAbuseProtection.Status status = protection.status(CLIENT_ADDRESS);

        assertEquals(1, status.resendsRemaining());
        assertEquals(0, status.resendBlockedSeconds());
        assertEquals(0, status.verificationBlockedSeconds());
    }

    private static AppProperties properties() {
        AppProperties properties = new AppProperties();
        properties.getSecurity().setJwtSecret("unit-test-rate-limit-secret");
        return properties;
    }
}
