package in.vitasyn.api.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.RemoteJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.data.DatabaseStore;
import in.vitasyn.api.data.DatabaseStore.Challenge;
import in.vitasyn.api.error.ApiException;
import in.vitasyn.api.security.SessionActivityService;
import in.vitasyn.api.security.TokenService;
import in.vitasyn.api.util.Values;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

@Service
public class AuthService {
    private static final long OTP_TTL_SECONDS = 120;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String LOGIN_PURPOSE = "login";
    private static final String RESET_PURPOSE = "password_reset";
    private static final char[] USER_ID_CHARS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();

    private final DatabaseStore store;
    private final TokenService tokens;
    private final OtpDelivery delivery;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties properties;
    private final OtpAbuseProtection otpAbuseProtection;
    private final SessionActivityService sessionActivity;
    private final RestClient restClient;

    public AuthService(
            DatabaseStore store,
            TokenService tokens,
            OtpDelivery delivery,
            PasswordEncoder passwordEncoder,
            AppProperties properties,
            OtpAbuseProtection otpAbuseProtection,
            SessionActivityService sessionActivity,
            RestClient.Builder restClientBuilder) {
        this.store = store;
        this.tokens = tokens;
        this.delivery = delivery;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.otpAbuseProtection = otpAbuseProtection;
        this.sessionActivity = sessionActivity;
        this.restClient = restClientBuilder.build();
    }

    public Map<String, Object> sendLoginOtp(Map<String, Object> body, String clientAddress) {
        LoginIdentifier login = normalizeIdentifier(Values.string(body, "identifier"));
        otpAbuseProtection.assertVerificationAllowed(clientAddress);
        String rateKey = rateKey("otp", clientAddress);
        if (!store.allowRequest(rateKey, 30, 900)
                || !store.allowRequest(rateKey("otp-recipient", login.value()), 3, 900)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many verification-code requests. Try again later.");
        }
        long sendCount = otpAbuseProtection.recordSend(clientAddress);
        String code = newOtp();
        UUID challengeId = issueChallenge(login.value(), LOGIN_PURPOSE, code);
        try {
            if (login.email()) delivery.sendEmail(login.value(), code, "Sign-in");
            else delivery.sendSms(login.value(), code);
        } catch (RuntimeException exception) {
            store.deleteChallenge(challengeId);
            throw exception;
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("expiresInSeconds", OTP_TTL_SECONDS);
        response.put("resendsRemaining", Math.max(0, 3 - sendCount));
        if (sendCount == 3) response.put("resendBlockedSeconds", 86_400);
        response.put("message", login.email() ? "OTP sent to your email." : "OTP sent to your phone.");
        return response;
    }

    public Map<String, Object> verifyLoginOtp(Map<String, Object> body, String clientAddress) {
        LoginIdentifier login = normalizeIdentifier(Values.string(body, "identifier"));
        String code = Values.string(body, "code");
        verifyChallenge(login.value(), LOGIN_PURPOSE, code, true, clientAddress);
        Map<String, Object> user;
        if (login.email()) {
            user = store.findUserByEmail(login.value());
            if (user == null) {
                user = store.insertUser(
                        newUserId(), "VitaSyn User", login.value(), "", 0, "other", false, null, null);
            }
        } else {
            user = store.findUserByPhone(login.value());
            if (user == null) {
                String digits = login.value().replaceAll("\\D", "");
                user = store.insertUser(
                        newUserId(), "VitaSyn User", "phone-" + digits + "@users.vitasyn.invalid",
                        login.value(), 0, "other", false, null, null);
            }
        }
        return session(user);
    }

    @Transactional
    public Map<String, Object> register(Map<String, Object> body, String clientAddress) {
        if (!store.allowRequest(rateKey("register", clientAddress), 10, 3600)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many account-creation attempts. Try again later.");
        }
        String name = Values.string(body, "name");
        String email = Values.email(Values.string(body, "email"));
        String phone = Values.string(body, "phone");
        String sex = Values.string(body, "sex").toLowerCase(Locale.ROOT);
        String password = rawString(body, "password");
        String confirm = rawString(body, "confirmPassword");
        int age = Values.integer(body, "age", -1);
        if (name.isBlank() || name.length() > 80 || email == null || !Values.validPhone(phone)
                || age < 1 || age > 120 || !validSex(sex) || !validPassword(password)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FIELDS",
                    "Enter valid profile details and a password with 12-72 UTF-8 bytes.");
        }
        if (!confirm.isBlank() && !password.equals(confirm)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "Passwords do not match.");
        }
        if (store.findUserByEmail(email) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS",
                    "An account with this email already exists. Try signing in.");
        }
        Map<String, Object> user = store.insertUser(
                newUserId(), name, email, phone, age, sex, true, passwordEncoder.encode(password), null);
        Map<String, Object> response = new LinkedHashMap<>(session(user));
        response.put("message", "Registration successful.");
        return response;
    }

    public Map<String, Object> login(Map<String, Object> body, String clientAddress) {
        String identifier = Values.string(body, "emailOrPhone");
        String password = rawString(body, "password");
        if (identifier.isBlank() || password.isBlank() || !withinBcryptLimit(password)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_FIELDS",
                    "Email/phone and password are required.");
        }
        String rateKey = rateKey("login", clientAddress);
        if (!store.allowRequest(rateKey, 30, 900)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many sign-in attempts. Try again later.");
        }
        Map<String, Object> user;
        if (identifier.matches("^\\+?\\d+$")) {
            user = store.findUserByPhone(identifier);
        } else {
            String email = Values.email(identifier);
            user = email == null ? null : store.findUserByEmail(email);
        }
        String passwordHash = user == null ? null : (String) user.get("password_hash");
        if (passwordHash == null || !passwordEncoder.matches(password, passwordHash)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIAL",
                    "Email/phone or password is incorrect.");
        }
        store.resetRateLimit(rateKey);
        return session(user);
    }

    public Map<String, Object> updateProfile(String authorization, Map<String, Object> body) {
        String userId = tokens.requireUserId(authorization);
        String name = Values.string(body, "name");
        int age = Values.integer(body, "age", -1);
        if (name.isBlank() || name.length() > 80 || age < 1 || age > 120) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Enter a name and a valid age from 1 to 120.");
        }
        store.updateProfile(userId, name, age);
        return session(store.findUserById(userId));
    }

    public Map<String, Object> verifyResetEmail(Map<String, Object> body) {
        String email = requireEmail(Values.string(body, "email"));
        Map<String, Object> user = store.findUserByEmail(email);
        if (user == null) throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                "No account was found for this email address.");
        return Map.of("success", true);
    }

    public Map<String, Object> verifyResetPhone(Map<String, Object> body, String clientAddress) {
        String email = requireEmail(Values.string(body, "email"));
        otpAbuseProtection.assertVerificationAllowed(clientAddress);
        if (!store.allowRequest(rateKey("reset-ip", clientAddress), 30, 900)
                || !store.allowRequest(rateKey("reset-email", email), 3, 900)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many password-reset attempts. Try again later.");
        }
        String last4 = Values.string(body, "last4Digits");
        Map<String, Object> user = store.findUserByEmail(email);
        if (user == null) throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                "No account was found for this email address.");
        String digits = String.valueOf(user.getOrDefault("phone", "")).replaceAll("\\D", "");
        if (last4.length() != 4 || digits.length() < 4
                || !MessageDigest.isEqual(
                        last4.getBytes(StandardCharsets.UTF_8),
                        digits.substring(digits.length() - 4).getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MOBILE", "The phone number did not match.");
        }
        String code = newOtp();
        otpAbuseProtection.recordSend(clientAddress);
        UUID challengeId = issueChallenge(email, RESET_PURPOSE, code, 300);
        try {
            delivery.sendEmail(email, code, "Password reset");
        } catch (RuntimeException exception) {
            store.deleteChallenge(challengeId);
            throw exception;
        }
        return Map.of("success", true,
                "message", "A verification code was sent to your registered email address.");
    }

    public Map<String, Object> verifyResetOtp(Map<String, Object> body, String clientAddress) {
        String email = requireEmail(Values.string(body, "email"));
        String otp = Values.string(body, "otp");
        verifyChallenge(email, RESET_PURPOSE, otp, false, clientAddress);
        return Map.of("success", true, "message", "OTP verified successfully.");
    }

    public Map<String, Object> resetPassword(Map<String, Object> body, String clientAddress) {
        String email = requireEmail(Values.string(body, "email"));
        String otp = Values.string(body, "otp");
        String password = rawString(body, "newPassword");
        String confirmation = rawString(body, "confirmPassword");
        if (!validPassword(password)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "Use a password with 12-72 UTF-8 bytes.");
        }
        if (!password.equals(confirmation)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "Passwords do not match.");
        }
        verifyChallenge(email, RESET_PURPOSE, otp, true, clientAddress);
        Map<String, Object> user = store.findUserByEmail(email);
        if (user == null) throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                "No account was found for this email address.");
        String userId = String.valueOf(user.get("user_id"));
        sessionActivity.revokeAll(userId);
        store.updatePassword(userId, passwordEncoder.encode(password));
        return Map.of("success", true, "message", "Password updated successfully.");
    }

    public Map<String, Object> otpStatus(String clientAddress) {
        OtpAbuseProtection.Status status = otpAbuseProtection.status(clientAddress);
        return Map.of(
                "success", true,
                "resendBlockedSeconds", status.resendBlockedSeconds(),
                "verificationBlockedSeconds", status.verificationBlockedSeconds(),
                "resendsRemaining", status.resendsRemaining());
    }

    public Map<String, Object> logout(String authorization) {
        TokenService.AccessSession session = tokens.requireAccessSession(authorization);
        sessionActivity.revoke(session.sessionId(), session.userId());
        return Map.of("success", true);
    }

    public Map<String, Object> addResult(String authorization, Map<String, Object> body) {
        String userId = tokens.requireUserId(authorization);
        String type = Values.string(body, "type");
        if (!type.equals("hair") && !type.equals("eye")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TYPE", "Result type must be hair or eye.");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        result.put("assessmentId", Values.string(body, "assessmentId"));
        result.put("score", Values.integer(body, "score", 0));
        result.put("condition", Values.string(body, "condition"));
        result.put("uniqueResultCode", Values.string(body, "uniqueResultCode"));
        result.put("reportTitle", Values.string(body, "reportTitle"));
        result.put("takenAt", Instant.now().toString());
        store.appendResult(userId, result);
        return Map.of("success", true, "message", "Result saved to user profile.");
    }

    public Map<String, Object> myResults(String authorization) {
        String userId = tokens.requireUserId(authorization);
        return Map.of("success", true, "data", store.listResults(userId));
    }

    public Map<String, Object> exchangeClerkSession(Map<String, Object> body, String clientAddress) {
        if (!store.allowRequest(rateKey("clerk-session", clientAddress), 20, 3600)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many social sign-in attempts. Try again later.");
        }
        AppProperties.Clerk clerk = properties.getClerk();
        String token = Values.string(body, "sessionToken");
        if (token.isBlank() || blank(clerk.getJwksUrl()) || blank(clerk.getIssuer())
                || blank(clerk.getSecretKey())) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Social sign-in is not configured on the server.");
        }
        try {
            DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
            RemoteJWKSet<SecurityContext> jwkSet = new RemoteJWKSet<>(
                    new URL(clerk.getJwksUrl()), new DefaultResourceRetriever(2000, 2000, 1024 * 1024));
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, jwkSet));
            JWTClaimsSet claims = processor.process(token, null);
            if (!clerk.getIssuer().equals(claims.getIssuer())
                    || claims.getExpirationTime() == null
                    || claims.getExpirationTime().toInstant().isBefore(Instant.now())
                    || claims.getSubject() == null) {
                throw new IllegalArgumentException("Invalid Clerk session claims.");
            }
            Map<?, ?> profile = restClient.get()
                    .uri("https://api.clerk.com/v1/users/{id}", claims.getSubject())
                    .headers(headers -> headers.setBearerAuth(clerk.getSecretKey()))
                    .retrieve()
                    .body(Map.class);
            if (profile == null) throw new IllegalArgumentException("Clerk user was not returned.");
            String email = clerkPrimaryEmail(profile);
            if (email == null) throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Your account must have a verified email address.");
            String firstName = profile.get("first_name") == null ? "" : String.valueOf(profile.get("first_name"));
            String lastName = profile.get("last_name") == null ? "" : String.valueOf(profile.get("last_name"));
            String name = String.join(" ", firstName, lastName).trim();
            Map<String, Object> user = store.findUserByClerkId(claims.getSubject());
            if (user == null) user = store.findUserByEmail(email);
            if (user == null) {
                user = store.insertUser(newUserId(),
                        name.isBlank() ? email.substring(0, email.indexOf('@')) : name,
                        email, "", 0, "other", true, null, claims.getSubject());
            } else {
                String linkedId = (String) user.get("clerk_id");
                if (linkedId != null && !linkedId.equals(claims.getSubject())) {
                    throw new ApiException(HttpStatus.CONFLICT,
                            "This email is already linked to another sign-in account.");
                }
                user = store.linkClerk(String.valueOf(user.get("user_id")), claims.getSubject(),
                        name.isBlank() ? String.valueOf(user.get("name")) : name);
            }
            return session(user);
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                    "Could not verify your social sign-in. Please try again.");
        }
    }

    private String clerkPrimaryEmail(Map<?, ?> profile) {
        Object addressesValue = profile.get("email_addresses");
        Object primaryId = profile.get("primary_email_address_id");
        if (!(addressesValue instanceof Iterable<?> addresses)) return null;
        for (Object value : addresses) {
            if (!(value instanceof Map<?, ?> address)) continue;
            if (!String.valueOf(primaryId).equals(String.valueOf(address.get("id")))) continue;
            String email = Values.email(String.valueOf(address.get("email_address")));
            Object verification = address.get("verification");
            if (verification instanceof Map<?, ?> verify
                    && "verified".equalsIgnoreCase(String.valueOf(verify.get("status")))) return email;
            return null;
        }
        return null;
    }

    private void verifyChallenge(
            String identifier, String purpose, String code, boolean consume, String clientAddress) {
        otpAbuseProtection.assertVerificationAllowed(clientAddress);
        if (!code.matches("^\\d{6}$")) {
            otpAbuseProtection.recordFailedVerification(clientAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_OTP", "The verification code is incorrect.");
        }
        Challenge challenge = store.findChallenge(identifier, purpose);
        if (challenge == null || !challenge.expiresAt().isAfter(Instant.now())) {
            if (challenge != null) store.deleteChallenge(challenge.id());
            throw new ApiException(HttpStatus.BAD_REQUEST, "OTP_EXPIRED",
                    "The verification code expired. Request a new one.");
        }
        if (challenge.attempts() >= 5) {
            if (consume) store.deleteChallenge(challenge.id());
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_ATTEMPTS_EXCEEDED",
                    "Too many incorrect attempts. Request a new code.");
        }
        if (!MessageDigest.isEqual(challenge.codeHash(), hashCode(code))) {
            store.incrementChallengeAttempts(challenge.id());
            otpAbuseProtection.recordFailedVerification(clientAddress);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_OTP", "The verification code is incorrect.");
        }
        otpAbuseProtection.resetFailedVerifications(clientAddress);
        if (consume) store.deleteChallenge(challenge.id());
    }

    private UUID issueChallenge(String identifier, String purpose, String code) {
        return issueChallenge(identifier, purpose, code, OTP_TTL_SECONDS);
    }

    private UUID issueChallenge(String identifier, String purpose, String code, long ttlSeconds) {
        UUID id = UUID.randomUUID();
        if (store.insertChallenge(id, identifier, purpose, hashCode(code),
                Instant.now().plusSeconds(ttlSeconds)) == 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait before requesting another verification code.");
        }
        return id;
    }

    private String rateKey(String purpose, String address) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                hashCode(purpose + ":" + String.valueOf(address))).substring(0, 40);
    }

    private String rawString(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private byte[] hashCode(String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    properties.getSecurity().getJwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(code.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not create OTP verification hash.", exception);
        }
    }

    private LoginIdentifier normalizeIdentifier(String value) {
        String identifier = value.trim();
        if (identifier.matches("^\\d+$")) {
            if (identifier.length() != 10) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDENTIFIER",
                        "Enter a valid 10-digit phone number or email address.");
            }
            return new LoginIdentifier("+91" + identifier, false);
        }
        String email = Values.email(identifier);
        if (email == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDENTIFIER",
                    "Enter a valid 10-digit phone number or email address.");
        }
        return new LoginIdentifier(email, true);
    }

    private String requireEmail(String value) {
        String email = Values.email(value);
        if (email == null) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Enter a valid email address.");
        return email;
    }

    private Map<String, Object> session(Map<String, Object> user) {
        Map<String, Object> publicUser = DatabaseStore.publicUser(user);
        String userId = String.valueOf(user.get("user_id"));
        TokenService.IssuedSession issuedSession = tokens.issueSession(
                userId, String.valueOf(user.get("email")));
        sessionActivity.open(issuedSession.sessionId(), userId);
        return tokens.session(issuedSession.token(), publicUser);
    }

    private String newOtp() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private String newUserId() {
        char[] value = new char[13];
        for (int index = 0; index < value.length; index++) {
            value[index] = USER_ID_CHARS[RANDOM.nextInt(USER_ID_CHARS.length)];
        }
        return new String(value);
    }

    private boolean validSex(String value) {
        return value.equals("male") || value.equals("female") || value.equals("other");
    }

    private boolean validPassword(String password) {
        return password.length() >= 12 && withinBcryptLimit(password);
    }

    private boolean withinBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private record LoginIdentifier(String value, boolean email) { }
}
