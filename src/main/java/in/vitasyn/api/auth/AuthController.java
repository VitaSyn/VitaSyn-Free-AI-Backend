package in.vitasyn.api.auth;

import in.vitasyn.api.security.TokenService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final TokenService tokens;

    public AuthController(AuthService auth, TokenService tokens) {
        this.auth = auth;
        this.tokens = tokens;
    }

    @PostMapping("/otp/send")
    public Map<String, Object> sendOtp(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.sendLoginOtp(body, request.getRemoteAddr());
    }

    @PostMapping("/otp/verify")
    public Map<String, Object> verifyOtp(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.verifyLoginOtp(body, request.getRemoteAddr());
    }

    @GetMapping("/otp/status")
    public Map<String, Object> otpStatus(HttpServletRequest request) {
        return auth.otpStatus(request.getRemoteAddr());
    }

    @GetMapping("/session")
    public Map<String, Object> session(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        tokens.requireUserId(authorization);
        return Map.of("success", true);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return auth.logout(authorization);
    }

    @PostMapping("/phone/send-otp")
    public Map<String, Object> sendPhoneOtp(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String phone = String.valueOf(body.getOrDefault("phone", "")).replaceAll("\\D", "");
        if (phone.length() > 10) phone = phone.substring(phone.length() - 10);
        return auth.sendLoginOtp(Map.of("identifier", phone), request.getRemoteAddr());
    }

    @PostMapping("/phone/verify-otp")
    public Map<String, Object> verifyPhoneOtp(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        String phone = String.valueOf(body.getOrDefault("phone", "")).replaceAll("\\D", "");
        String code = String.valueOf(body.getOrDefault("code", body.getOrDefault("otp", "")));
        if (phone.length() > 10) phone = phone.substring(phone.length() - 10);
        return auth.verifyLoginOtp(Map.of("identifier", phone, "code", code), request.getRemoteAddr());
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.register(body, request.getRemoteAddr()));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.login(body, request.getRemoteAddr());
    }

    @PostMapping("/profile")
    public Map<String, Object> profile(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        return auth.updateProfile(authorization, body);
    }

    @PostMapping("/google/session")
    public Map<String, Object> clerkSession(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.exchangeClerkSession(body, request.getRemoteAddr());
    }

    @PostMapping("/forgot-password/verify-email")
    public Map<String, Object> verifyResetEmail(@RequestBody Map<String, Object> body) {
        return auth.verifyResetEmail(body);
    }

    @PostMapping("/forgot-password/verify-phone")
    public Map<String, Object> verifyResetPhone(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.verifyResetPhone(body, request.getRemoteAddr());
    }

    @PostMapping("/forgot-password/verify-otp")
    public Map<String, Object> verifyResetOtp(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.verifyResetOtp(body, request.getRemoteAddr());
    }

    @PostMapping("/forgot-password/reset-password")
    public Map<String, Object> resetPassword(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return auth.resetPassword(body, request.getRemoteAddr());
    }

    @PostMapping("/add-result")
    public Map<String, Object> addResult(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        return auth.addResult(authorization, body);
    }

    @GetMapping("/my-results")
    public Map<String, Object> myResults(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return auth.myResults(authorization);
    }
}
