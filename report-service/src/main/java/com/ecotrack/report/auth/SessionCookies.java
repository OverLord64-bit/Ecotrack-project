package com.ecotrack.report.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;

/**
 * Each space has its own HttpOnly cookie, scoped by Path to its own API prefix, so the browser never sends the agent
 * session to citizen endpoints (and vice versa), and a citizen login cannot replace an agent login in the same browser.
 */
@Component
public class SessionCookies {

    public static final String CITIZEN_COOKIE = "ECOTRACK_CITIZEN_SESSION";
    public static final String AGENT_COOKIE = "ECOTRACK_AGENT_SESSION";
    public static final String CITIZEN_PATH = "/api/v1/citizen";
    public static final String AGENT_PATH = "/api/v1/agent";

    private final AuthProperties properties;

    public SessionCookies(AuthProperties properties) {
        this.properties = properties;
    }

    public static String cookieName(Role role) {
        return role == Role.CITIZEN ? CITIZEN_COOKIE : AGENT_COOKIE;
    }

    public static String cookiePath(Role role) {
        return role == Role.CITIZEN ? CITIZEN_PATH : AGENT_PATH;
    }

    public String read(HttpServletRequest request, Role role) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String name = cookieName(role);
        return Arrays.stream(cookies)
                .filter(cookie -> name.equals(cookie.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }

    public ResponseCookie create(Role role, String token) {
        return build(role, token, properties.sessionTtl());
    }

    public ResponseCookie clear(Role role) {
        return build(role, "", Duration.ZERO);
    }

    private ResponseCookie build(Role role, String value, Duration maxAge) {
        return ResponseCookie.from(cookieName(role), value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path(cookiePath(role))
                .maxAge(maxAge)
                .build();
    }
}
