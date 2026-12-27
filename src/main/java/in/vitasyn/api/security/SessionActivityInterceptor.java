package in.vitasyn.api.security;

import in.vitasyn.api.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class SessionActivityInterceptor implements HandlerInterceptor {
    private final TokenService tokens;
    private final SessionActivityService sessions;

    public SessionActivityInterceptor(TokenService tokens, SessionActivityService sessions) {
        this.tokens = tokens;
        this.sessions = sessions;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        String authorization = request.getHeader("Authorization");
        if (!StringUtils.hasText(authorization) || !authorization.startsWith("Bearer ")) return true;
        TokenService.AccessSession session = tokens.requireAccessSession(authorization);
        sessions.touch(session.sessionId(), session.userId());
        return true;
    }
}
