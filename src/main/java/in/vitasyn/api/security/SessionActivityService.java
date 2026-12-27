package in.vitasyn.api.security;

import in.vitasyn.api.error.ApiException;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SessionActivityService {
    private static final Logger LOG = LoggerFactory.getLogger(SessionActivityService.class);
    private static final long IDLE_TIMEOUT_SECONDS = 30 * 60;
    private static final DefaultRedisScript<Long> OPEN_SESSION = script("""
            redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[3])
            redis.call('SADD', KEYS[2], ARGV[2])
            redis.call('EXPIRE', KEYS[2], ARGV[3])
            return 1
            """);
    private static final DefaultRedisScript<Long> TOUCH_SESSION = script("""
            local userId = redis.call('GET', KEYS[1])
            if not userId then return 0 end
            if userId ~= ARGV[1] then return -1 end
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            redis.call('SADD', KEYS[2], ARGV[2])
            redis.call('EXPIRE', KEYS[2], ARGV[3])
            return 1
            """);
    private static final DefaultRedisScript<Long> REVOKE_SESSION = script("""
            redis.call('DEL', KEYS[1])
            redis.call('SREM', KEYS[2], ARGV[1])
            return 1
            """);
    private static final DefaultRedisScript<Long> REVOKE_USER_SESSIONS = script("""
            local sessionIds = redis.call('SMEMBERS', KEYS[1])
            for _, sessionId in ipairs(sessionIds) do
              redis.call('DEL', ARGV[1] .. sessionId)
            end
            redis.call('DEL', KEYS[1])
            return #sessionIds
            """);

    private final StringRedisTemplate redis;

    public SessionActivityService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void open(String sessionId, String userId) {
        Long created = execute(() -> redis.execute(
                OPEN_SESSION,
                List.of(sessionKey(sessionId, userId), userSessionsKey(userId)),
                userId,
                sessionId,
                Long.toString(IDLE_TIMEOUT_SECONDS)));
        if (created == null || created != 1) throw redisUnavailable();
    }

    public void touch(String sessionId, String userId) {
        Long active = execute(() -> redis.execute(
                TOUCH_SESSION,
                List.of(sessionKey(sessionId, userId), userSessionsKey(userId)),
                userId,
                sessionId,
                Long.toString(IDLE_TIMEOUT_SECONDS)));
        if (active == null) throw redisUnavailable();
        if (active != 1) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED",
                    "Your session expired. Please sign in again.");
        }
    }

    public void revoke(String sessionId, String userId) {
        Long revoked = execute(() -> redis.execute(
                REVOKE_SESSION,
                List.of(sessionKey(sessionId, userId), userSessionsKey(userId)),
                sessionId));
        if (revoked == null) throw redisUnavailable();
    }

    public void revokeAll(String userId) {
        Long revoked = execute(() -> redis.execute(
                REVOKE_USER_SESSIONS,
                List.of(userSessionsKey(userId)),
                sessionKeyPrefix(userId)));
        if (revoked == null) throw redisUnavailable();
    }

    private <T> T execute(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException exception) {
            LOG.error("Redis-backed session activity check failed", exception);
            throw redisUnavailable();
        }
    }

    private ApiException redisUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SESSION_SECURITY_UNAVAILABLE",
                "Session security is temporarily unavailable. Please try again shortly.");
    }

    private static String sessionKey(String sessionId, String userId) {
        return sessionKeyPrefix(userId) + sessionId;
    }

    private static String sessionKeyPrefix(String userId) {
        return "vitasyn:session:{" + userId + "}:";
    }

    private static String userSessionsKey(String userId) {
        return "vitasyn:user-sessions:{" + userId + "}";
    }

    private static DefaultRedisScript<Long> script(String source) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(source);
        script.setResultType(Long.class);
        return script;
    }
}
