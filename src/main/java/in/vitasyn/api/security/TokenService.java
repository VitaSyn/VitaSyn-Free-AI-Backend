package in.vitasyn.api.security;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.error.ApiException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final SecretKey signingKey;
    private final AppProperties properties;

    public TokenService(SecretKey signingKey, AppProperties properties) {
        this.signingKey = signingKey;
        this.properties = properties;
    }

    public String issue(String userId, String email) {
        return issueSession(userId, email).token();
    }

    public IssuedSession issueSession(String userId, String email) {
        Instant now = Instant.now();
        String sessionId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .id(sessionId)
                .subject(userId)
                .issuer("vitasyn-api")
                .claim("purpose", "access")
                .claim("email", email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.getSecurity().getJwtTtl())))
                .signWith(signingKey)
                .compact();
        return new IssuedSession(sessionId, token);
    }

    public String issueHairVerification(String userId, int hairStage, String description) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .claim("purpose", "hair_verification")
                .claim("hairStage", hairStage)
                .claim("description", description)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(signingKey)
                .compact();
    }

    public Map<String, Object> requireHairVerification(String token, String userId) {
        try {
            var claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(token).getPayload();
            if (!"hair_verification".equals(claims.get("purpose", String.class))
                    || !userId.equals(claims.getSubject())) {
                throw new IllegalArgumentException("Invalid verification token purpose.");
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("hairStage", claims.get("hairStage", Integer.class));
            values.put("description", claims.get("description", String.class));
            return values;
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Please verify a suitable hair photo again before generating the report.");
        }
    }

    public String requireUserId(String authorization) {
        return requireAccessSession(authorization).userId();
    }

    public AccessSession requireAccessSession(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Please sign in again.");
        }
        try {
            Claims claims = Jwts.parser().verifyWith(signingKey)
                    .requireIssuer("vitasyn-api")
                    .require("purpose", "access")
                    .build()
                    .parseSignedClaims(authorization.substring(7)).getPayload();
            if (claims.getSubject() == null || claims.getSubject().isBlank()
                    || claims.getId() == null || claims.getId().isBlank()) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Invalid or expired token.");
            }
            return new AccessSession(claims.getSubject(), claims.getId());
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Invalid or expired token.");
        }
    }

    public Map<String, Object> session(String token, Map<String, Object> user) {
        return Map.of("success", true, "token", token, "user", user);
    }

    public record IssuedSession(String sessionId, String token) { }
    public record AccessSession(String userId, String sessionId) { }
}
