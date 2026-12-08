package com.ecotrack.report.web.citizen;

import com.ecotrack.report.auth.AuthDtos.CitizenLoginRequest;
import com.ecotrack.report.auth.AuthDtos.CitizenRegisterRequest;
import com.ecotrack.report.auth.AuthDtos.MeResponse;
import com.ecotrack.report.auth.AuthService;
import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.auth.Role;
import com.ecotrack.report.auth.SessionCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Citizen sign-up, login and logout. Completely separate from the agent login. */
@RestController
@RequestMapping("/api/v1/citizen/auth")
public class CitizenAuthController {

    private final AuthService authService;
    private final SessionCookies cookies;

    public CitizenAuthController(AuthService authService, SessionCookies cookies) {
        this.authService = authService;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    public ResponseEntity<MeResponse> register(@Valid @RequestBody CitizenRegisterRequest request) {
        authService.registerCitizen(request.email(), request.fullName(), request.password());
        AuthService.LoginResult login = authService.loginCitizen(request.email(), request.password());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, cookies.create(Role.CITIZEN, login.token()).toString())
                .body(MeResponse.of(login.user()));
    }

    @PostMapping("/login")
    public ResponseEntity<MeResponse> login(@Valid @RequestBody CitizenLoginRequest request) {
        AuthService.LoginResult login = authService.loginCitizen(request.email(), request.password());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(Role.CITIZEN, login.token()).toString())
                .body(MeResponse.of(login.user()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout(cookies.read(request, Role.CITIZEN));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.clear(Role.CITIZEN).toString())
                .build();
    }

    @GetMapping("/me")
    public MeResponse me(AuthenticatedUser user) {
        return MeResponse.of(user);
    }
}
