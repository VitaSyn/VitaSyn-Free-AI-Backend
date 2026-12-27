package in.vitasyn.api.data;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.vitasyn.api.error.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.stereotype.Repository;

@Repository
public class DatabaseStore {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final TypeReference<List<Map<String, Object>>> LIST_TYPE = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public DatabaseStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Map<String, Object> findUserByEmail(String email) {
        return queryUser("SELECT * FROM app_users WHERE email = ?", email);
    }

    public Map<String, Object> findUserById(String userId) {
        return queryUser("SELECT * FROM app_users WHERE user_id = ?", userId);
    }

    public Map<String, Object> findUserByClerkId(String clerkId) {
        return queryUser("SELECT * FROM app_users WHERE clerk_id = ?", clerkId);
    }

    public Map<String, Object> findUserByPhone(String phone) {
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 10) return null;
        return jdbc.query(
                        "SELECT * FROM app_users WHERE regexp_replace(phone, '[^0-9]', '', 'g') = ? "
                                + "OR right(regexp_replace(phone, '[^0-9]', '', 'g'), 10) = ? "
                                + "ORDER BY created_at LIMIT 1",
                        USER_MAPPER,
                        digits,
                        digits.length() > 10 ? digits.substring(digits.length() - 10) : digits)
                .stream().findFirst().orElse(null);
    }

    public Map<String, Object> findUserByPhoneSuffix(String phone) {
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 10) return null;
        String suffix = digits.substring(digits.length() - 10);
        return jdbc.query(
                        "SELECT * FROM app_users WHERE right(regexp_replace(phone, '[^0-9]', '', 'g'), 10) = ? "
                                + "ORDER BY created_at LIMIT 1",
                        USER_MAPPER,
                        suffix)
                .stream().findFirst().orElse(null);
    }

    public Map<String, Object> insertUser(
            String userId,
            String name,
            String email,
            String phone,
            int age,
            String sex,
            boolean profileComplete,
            String passwordHash,
            String clerkId) {
        jdbc.update(
                "INSERT INTO app_users (user_id, name, email, phone, age, sex, profile_complete, password_hash, clerk_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId, name, email, phone, age, sex, profileComplete, passwordHash, clerkId);
        return findUserById(userId);
    }

    public void updateProfile(String userId, String name, int age) {
        int updated = jdbc.update(
                "UPDATE app_users SET name = ?, age = ?, profile_complete = TRUE, updated_at = now() WHERE user_id = ?",
                name, age, userId);
        if (updated == 0) throw new ApiException(HttpStatus.NOT_FOUND, "User not found.");
    }

    public void updatePassword(String userId, String passwordHash) {
        int updated = jdbc.update(
                "UPDATE app_users SET password_hash = ?, updated_at = now() WHERE user_id = ?",
                passwordHash, userId);
        if (updated == 0) throw new ApiException(HttpStatus.NOT_FOUND, "User not found.");
    }

    public Map<String, Object> linkClerk(String userId, String clerkId, String name) {
        jdbc.update(
                "UPDATE app_users SET clerk_id = ?, name = ?, profile_complete = TRUE, updated_at = now() WHERE user_id = ?",
                clerkId, name, userId);
        return findUserById(userId);
    }

    public int insertChallenge(UUID id, String identifier, String purpose, byte[] codeHash, Instant expiresAt) {
        return jdbc.update(
                "INSERT INTO auth_challenges (challenge_id, identifier, purpose, code_hash, expires_at, attempts) "
                        + "VALUES (?, ?, ?, ?, ?, 0) "
                        + "ON CONFLICT (identifier, purpose) DO UPDATE SET challenge_id = EXCLUDED.challenge_id, "
                        + "code_hash = EXCLUDED.code_hash, expires_at = EXCLUDED.expires_at, attempts = 0, created_at = now() "
                        + "WHERE auth_challenges.created_at <= now() - interval '60 seconds'",
                id, identifier, purpose, codeHash, Timestamp.from(expiresAt));
    }

    public boolean allowRequest(String key, int maxAttempts, int windowSeconds) {
        try {
            jdbc.queryForObject(
                    "INSERT INTO auth_rate_limits (rate_key, window_started_at, attempts) VALUES (?, now(), 1) "
                            + "ON CONFLICT (rate_key) DO UPDATE SET "
                            + "window_started_at = CASE WHEN auth_rate_limits.window_started_at <= "
                            + "now() - (? * interval '1 second') THEN now() ELSE auth_rate_limits.window_started_at END, "
                            + "attempts = CASE WHEN auth_rate_limits.window_started_at <= "
                            + "now() - (? * interval '1 second') THEN 1 ELSE auth_rate_limits.attempts + 1 END "
                            + "WHERE auth_rate_limits.window_started_at <= now() - (? * interval '1 second') "
                            + "OR auth_rate_limits.attempts < ? RETURNING attempts",
                    Integer.class, key, windowSeconds, windowSeconds, windowSeconds, maxAttempts);
            return true;
        } catch (EmptyResultDataAccessException exception) {
            return false;
        }
    }

    public void resetRateLimit(String key) {
        jdbc.update("DELETE FROM auth_rate_limits WHERE rate_key = ?", key);
    }

    public void cleanupExpiredSecurityRecords() {
        jdbc.update("DELETE FROM auth_challenges WHERE expires_at < now()");
        jdbc.update("DELETE FROM auth_rate_limits WHERE window_started_at < now() - interval '1 day'");
    }

    public Challenge findChallenge(String identifier, String purpose) {
        List<Challenge> rows = jdbc.query(
                "SELECT challenge_id, code_hash, expires_at, attempts FROM auth_challenges "
                        + "WHERE identifier = ? AND purpose = ?",
                (rs, rowNum) -> new Challenge(
                        rs.getObject("challenge_id", UUID.class),
                        rs.getBytes("code_hash"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getInt("attempts")),
                identifier, purpose);
        return rows.stream().findFirst().orElse(null);
    }

    public int incrementChallengeAttempts(UUID id) {
        return jdbc.update("UPDATE auth_challenges SET attempts = attempts + 1 WHERE challenge_id = ? AND attempts < 5", id);
    }

    public void deleteChallenge(UUID id) {
        jdbc.update("DELETE FROM auth_challenges WHERE challenge_id = ?", id);
    }

    public String insertAssessment(
            String userId,
            String type,
            Map<String, Object> hairData,
            Map<String, Object> eyeData,
            Map<String, Object> scores,
            Map<String, Object> report,
            String language) {
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO assessments (assessment_id, user_id, assessment_type, hair_data, eye_data, scores, generated_report, language) "
                        + "VALUES (?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?)",
                id, userId, type, json(hairData), json(eyeData), json(scores), json(report), language);
        return id;
    }

    public List<Map<String, Object>> listAssessments(String userId, int limit) {
        return jdbc.query(
                "SELECT assessment_id, assessment_type, hair_data, eye_data, scores, generated_report, language, created_at "
                        + "FROM assessments WHERE user_id = ? ORDER BY created_at DESC LIMIT ?",
                ASSESSMENT_MAPPER,
                userId, limit);
    }

    public Map<String, Object> findAssessment(String userId, String assessmentId) {
        return jdbc.query(
                        "SELECT assessment_id, assessment_type, hair_data, eye_data, scores, generated_report, language, created_at "
                                + "FROM assessments WHERE user_id = ? AND assessment_id = ?",
                        ASSESSMENT_MAPPER,
                        userId, assessmentId)
                .stream().findFirst().orElse(null);
    }

    public void appendResult(String userId, Map<String, Object> result) {
        jdbc.update(
                "UPDATE app_users SET results = results || jsonb_build_array(?::jsonb), updated_at = now() WHERE user_id = ?",
                json(result), userId);
    }

    public List<Map<String, Object>> listResults(String userId) {
        return jdbc.query(
                "SELECT results FROM app_users WHERE user_id = ?",
                (rs, rowNum) -> parseList(rs.getString("results")),
                userId)
                .stream().findFirst().orElseGet(List::of);
    }

    public static Map<String, Object> publicUser(Map<String, Object> user) {
        Map<String, Object> safe = new LinkedHashMap<>();
        for (String key : List.of(
                "user_id", "name", "email", "phone", "age", "sex", "profile_complete", "results")) {
            if (user.containsKey(key)) {
                String publicKey = switch (key) {
                    case "user_id" -> "userId";
                    case "profile_complete" -> "profileComplete";
                    default -> key;
                };
                safe.put(publicKey, user.get(key));
            }
        }
        return safe;
    }

    private Map<String, Object> queryUser(String sql, Object parameter) {
        return jdbc.query(sql, USER_MAPPER, parameter).stream().findFirst().orElse(null);
    }

    private String json(Object value) {
        if (value == null) return null;
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize database JSON.", exception);
        }
    }

    private List<Map<String, Object>> parseList(String value) {
        if (value == null || value.isBlank()) return new ArrayList<>();
        try {
            return mapper.readValue(value, LIST_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to parse database JSON.", exception);
        }
    }

    private Map<String, Object> parseMap(String value) {
        if (value == null || value.isBlank()) return Map.of();
        try {
            return mapper.readValue(value, MAP_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to parse database JSON.", exception);
        }
    }

    private final RowMapper<Map<String, Object>> USER_MAPPER = (rs, rowNum) -> {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("user_id", rs.getString("user_id"));
        user.put("name", rs.getString("name"));
        user.put("email", rs.getString("email"));
        user.put("phone", rs.getString("phone"));
        user.put("age", rs.getInt("age"));
        user.put("sex", rs.getString("sex"));
        user.put("profile_complete", rs.getBoolean("profile_complete"));
        user.put("password_hash", rs.getString("password_hash"));
        user.put("clerk_id", rs.getString("clerk_id"));
        user.put("results", parseList(rs.getString("results")));
        return user;
    };

    private final RowMapper<Map<String, Object>> ASSESSMENT_MAPPER = (rs, rowNum) -> {
        Map<String, Object> assessment = new LinkedHashMap<>();
        assessment.put("_id", rs.getString("assessment_id"));
        assessment.put("type", rs.getString("assessment_type"));
        assessment.put("hairData", parseMap(rs.getString("hair_data")));
        assessment.put("eyeData", parseMap(rs.getString("eye_data")));
        assessment.put("scores", parseMap(rs.getString("scores")));
        assessment.put("generatedReport", parseMap(rs.getString("generated_report")));
        assessment.put("language", rs.getString("language"));
        assessment.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
        return assessment;
    };

    public record Challenge(UUID id, byte[] codeHash, Instant expiresAt, int attempts) { }
}
