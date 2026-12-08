package com.ecotrack.report.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    private CitizenAccountRepository citizens;
    private AgentAccountRepository agents;
    private AuthSessionRepository sessions;
    private AuthService service;

    @BeforeEach
    void setUp() {
        citizens = mock(CitizenAccountRepository.class);
        agents = mock(AgentAccountRepository.class);
        sessions = mock(AuthSessionRepository.class);
        AuthProperties properties = new AuthProperties(Duration.ofHours(8), false, null);
        service = new AuthService(citizens, agents, sessions, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void citizenLoginStoresOnlyTheTokenHash() {
        CitizenAccount account = new CitizenAccount("amina@example.org", "Amina", new BCryptPasswordEncoder().encode("secret-pass"));
        when(citizens.findByEmail("amina@example.org")).thenReturn(Optional.of(account));

        AuthService.LoginResult login = service.loginCitizen("  Amina@Example.org ", "secret-pass");

        ArgumentCaptor<AuthSession> saved = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessions).save(saved.capture());
        assertEquals(Role.CITIZEN, saved.getValue().getRole());
        assertEquals(AuthService.hash(login.token()), saved.getValue().getTokenHash());
        assertNotEquals(login.token(), saved.getValue().getTokenHash());
        assertEquals(NOW.plus(Duration.ofHours(8)), saved.getValue().getExpiresAt());
    }

    @Test
    void wrongPasswordAndUnknownAccountGiveTheSameAnswer() {
        CitizenAccount account = new CitizenAccount("amina@example.org", "Amina", new BCryptPasswordEncoder().encode("secret-pass"));
        when(citizens.findByEmail("amina@example.org")).thenReturn(Optional.of(account));

        ResponseStatusException wrong = assertThrows(ResponseStatusException.class,
                () -> service.loginCitizen("amina@example.org", "nope"));
        ResponseStatusException unknown = assertThrows(ResponseStatusException.class,
                () -> service.loginCitizen("nobody@example.org", "nope"));

        assertEquals(HttpStatus.UNAUTHORIZED, wrong.getStatusCode());
        assertEquals(wrong.getStatusCode(), unknown.getStatusCode());
        assertEquals(wrong.getReason(), unknown.getReason());
        verify(sessions, never()).save(any());
    }

    @Test
    void aCitizenAccountCannotSignInAsAnAgent() {
        when(agents.findByUsername("amina@example.org")).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.loginAgent("amina@example.org", "secret-pass"));
    }

    @Test
    void aSessionIsOnlyValidInItsOwnSpace() {
        String token = "token";
        when(sessions.findById(AuthService.hash(token))).thenReturn(Optional.of(
                new AuthSession(AuthService.hash(token), Role.CITIZEN, UUID.randomUUID(), "Amina", NOW, NOW.plusSeconds(60))));

        assertTrue(service.resolve(token, Role.CITIZEN).isPresent());
        assertTrue(service.resolve(token, Role.AGENT).isEmpty());
    }

    @Test
    void anExpiredSessionIsRejected() {
        String token = "token";
        when(sessions.findById(AuthService.hash(token))).thenReturn(Optional.of(
                new AuthSession(AuthService.hash(token), Role.AGENT, UUID.randomUUID(), "Agent", NOW.minusSeconds(120), NOW.minusSeconds(1))));

        assertTrue(service.resolve(token, Role.AGENT).isEmpty());
    }

    @Test
    void registeringTheSameEmailTwiceIsAConflict() {
        when(citizens.existsByEmail("amina@example.org")).thenReturn(true);

        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> service.registerCitizen("Amina@example.org", "Amina", "secret-pass"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
    }
}
