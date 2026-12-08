package com.ecotrack.report.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/** Rejects (401) every request of one space that does not carry a valid session cookie of that same space. */
public class SessionInterceptor implements HandlerInterceptor {

    public static final String USER_ATTRIBUTE = SessionInterceptor.class.getName() + ".user";

    private final Role role;
    private final AuthService authService;
    private final SessionCookies cookies;

    public SessionInterceptor(Role role, AuthService authService, SessionCookies cookies) {
        this.role = role;
        this.authService = authService;
        this.cookies = cookies;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        AuthenticatedUser user = authService.resolve(cookies.read(request, role), role)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required"));
        request.setAttribute(USER_ATTRIBUTE, user);
        return true;
    }
}
