package in.vitasyn.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import in.vitasyn.api.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;

class SessionActivityServiceTest {
    @Test
    void activeSessionActivityRefreshesThirtyMinuteExpiry() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        doReturn(1L).when(redis).execute(
                any(DefaultRedisScript.class), anyList(), any(Object[].class));
        SessionActivityService sessions = new SessionActivityService(redis);

        sessions.touch("session-123", "user-123");

        org.mockito.ArgumentCaptor<List<String>> keys =
                org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.ArgumentCaptor<Object[]> arguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(redis).execute(any(DefaultRedisScript.class), keys.capture(), arguments.capture());
        assertEquals(List.of(
                "vitasyn:session:{user-123}:session-123",
                "vitasyn:user-sessions:{user-123}"), keys.getValue());
        assertEquals("user-123", arguments.getValue()[0]);
        assertEquals("session-123", arguments.getValue()[1]);
        assertEquals("1800", arguments.getValue()[2]);
    }

    @Test
    void missingSessionIsRejectedAsExpired() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        doReturn(0L).when(redis).execute(
                any(DefaultRedisScript.class), anyList(), any(Object[].class));
        SessionActivityService sessions = new SessionActivityService(redis);

        ApiException exception = assertThrows(
                ApiException.class, () -> sessions.touch("session-123", "user-123"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        assertEquals("SESSION_EXPIRED", exception.getCode());
    }
}
