package com.ecotrack.report.web.agent;

import com.ecotrack.report.auth.AuthDtos.AgentLoginRequest;
import com.ecotrack.report.auth.AuthDtos.MeResponse;
import com.ecotrack.report.auth.AuthService;
import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.auth.Role;
import com.ecotrack.report.auth.SessionCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Agent login and logout. There is no agent sign-up: accounts are provisioned by the operator. */
@RestController
@RequestMapping("/api/v1/agent/auth")
public class AgentAuthController {

    private final AuthService authService;
    private final SessionCookies cookies;

    public AgentAuthController(AuthService authService, SessionCookies cookies) {
        this.authService = authService;
        this.cookies = cookies;
    }

    @PostMapping("/login")
    public ResponseEntity<MeResponse> login(@Valid @RequestBody AgentLoginRequest request) {
        AuthService.LoginResult login = authService.loginAgent(request.username(), request.password());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(Role.AGENT, login.token()).toString())
                .body(MeResponse.of(login.user()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout(cookies.read(request, Role.AGENT));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.clear(Role.AGENT).toString())
                .build();
    }

    @GetMapping("/me")
    public MeResponse me(AuthenticatedUser user) {
        return MeResponse.of(user);
    }
}
