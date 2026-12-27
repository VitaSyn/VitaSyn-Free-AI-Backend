package in.vitasyn.api.auth;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class OtpAbuseProtection {
    private static final Logger LOG = LoggerFactory.getLogger(OtpAbuseProtection.class);
    private static final long SEND_WINDOW_SECONDS = TimeUnit.DAYS.toSeconds(1);
    private static final long VERIFICATION_LOCK_SECONDS = TimeUnit.HOURS.toSeconds(1);

    private static final DefaultRedisScript<Long> RECORD_SEND = script("""
            if redis.call('EXISTS', KEYS[2]) == 1 then
              local ttl = redis.call('TTL', KEYS[2])
              if ttl < 0 then ttl = tonumber(ARGV[2]) end
              if ttl == 0 then ttl = 1 end
              return -ttl
            end
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            if count > 3 then
              redis.call('SET', KEYS[2], '1', 'EX', ARGV[2])
              return -tonumber(ARGV[2])
            end
            if count == 3 then
              redis.call('SET', KEYS[2], '1', 'EX', ARGV[2])
              redis.call('EXPIRE', KEYS[1], ARGV[2])
            end
            return count
            """);

    private static final DefaultRedisScript<Long> RECORD_FAILURE = script("""
            if redis.call('EXISTS', KEYS[2]) == 1 then
              local ttl = redis.call('TTL', KEYS[2])
              if ttl < 0 then ttl = tonumber(ARGV[2]) end
              if ttl == 0 then ttl = 1 end
              return -ttl
            end
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            if count >= tonumber(ARGV[3]) then
              redis.call('SET', KEYS[2], '1', 'EX', ARGV[2])
              redis.call('EXPIRE', KEYS[1], ARGV[2])
              return -tonumber(ARGV[2])
            end
            return count
            """);

    private final StringRedisTemplate redis;
    private final AppProperties properties;

    public OtpAbuseProtection(StringRedisTemplate redis, AppProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public long recordSend(String clientAddress) {
        String digest = addressDigest(clientAddress);
        Long count = execute(() -> redis.execute(
                RECORD_SEND,
                List.of(redisKey("send", digest), redisKey("send-block", digest)),
                Long.toString(SEND_WINDOW_SECONDS),
                Long.toString(SEND_WINDOW_SECONDS)));
        if (count == null) throw redisUnavailable();
        if (count < 0) {
            long retryAfterSeconds = -count;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_RESEND_LIMIT",
                    "OTP requests from this network are paused for 24 hours.", retryAfterSeconds);
        }
        return count;
    }

    public void assertVerificationAllowed(String clientAddress) {
        long retryAfterSeconds = lockTtl(
                redisKey("verify-block", addressDigest(clientAddress)), VERIFICATION_LOCK_SECONDS);
        if (retryAfterSeconds > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_IP_LOCKED",
                    "Too many incorrect codes. OTP verification is paused for one hour.", retryAfterSeconds);
        }
    }

    public void recordFailedVerification(String clientAddress) {
        String digest = addressDigest(clientAddress);
        Long result = execute(() -> redis.execute(
                RECORD_FAILURE,
                List.of(redisKey("verify-fail", digest), redisKey("verify-block", digest)),
                Long.toString(VERIFICATION_LOCK_SECONDS),
                Long.toString(VERIFICATION_LOCK_SECONDS),
                "5"));
        if (result == null) throw redisUnavailable();
        if (result < 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_IP_LOCKED",
                    "Too many incorrect codes. OTP verification is paused for one hour.", -result);
        }
    }

    public void resetFailedVerifications(String clientAddress) {
        String digest = addressDigest(clientAddress);
        execute(() -> redis.delete(List.of(
                redisKey("verify-fail", digest),
                redisKey("verify-block", digest))));
    }

    public Status status(String clientAddress) {
        String digest = addressDigest(clientAddress);
        long resendBlocked = lockTtl(
                redisKey("send-block", digest), SEND_WINDOW_SECONDS);
        long verificationBlocked = lockTtl(
                redisKey("verify-block", digest), VERIFICATION_LOCK_SECONDS);
        String countValue = execute(() -> redis.opsForValue().get(
                redisKey("send", digest)));
        long sendCount = countValue == null ? 0 : parseCounter(countValue);
        int resendsRemaining = resendBlocked > 0 ? 0
                : (int) Math.max(0, 2 - Math.max(0, sendCount - 1));
        return new Status(resendBlocked, verificationBlocked, resendsRemaining);
    }

    private long lockTtl(String key, long defaultTtl) {
        Long ttl = execute(() -> redis.getExpire(key, TimeUnit.SECONDS));
        if (ttl == null || ttl == -2) return 0;
        if (ttl == 0) return 1;
        return ttl > 0 ? ttl : defaultTtl;
    }

    private String addressDigest(String clientAddress) {
        if (!StringUtils.hasText(clientAddress)) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CLIENT_ADDRESS_UNAVAILABLE",
                    "OTP protection is temporarily unavailable.");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    properties.getSecurity().getJwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(
                    ("vitasyn:otp-ip:" + clientAddress.trim()).getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not derive an OTP rate-limit key.", exception);
        }
    }

    private <T> T execute(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException exception) {
            LOG.error("Redis-backed OTP protection failed", exception);
            throw redisUnavailable();
        }
    }

    private long parseCounter(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            LOG.error("Invalid Redis OTP counter value");
            throw redisUnavailable();
        }
    }

    private ApiException redisUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_SECURITY_UNAVAILABLE",
                "OTP security is temporarily unavailable. Please try again shortly.");
    }

    private static String redisKey(String purpose, String digest) {
        return "vitasyn:otp:" + purpose + ":{" + digest + "}";
    }

    private static DefaultRedisScript<Long> script(String source) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(source);
        script.setResultType(Long.class);
        return script;
    }

    public record Status(long resendBlockedSeconds, long verificationBlockedSeconds, int resendsRemaining) { }
}
