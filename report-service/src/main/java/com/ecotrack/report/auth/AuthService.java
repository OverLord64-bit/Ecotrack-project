package com.ecotrack.report.auth;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Citizen and agent authentication. The two kinds of accounts are stored in separate tables and every session is
 * bound to one {@link Role}: a citizen session is never accepted by the agent space and the other way round.
 */
@Service
public class AuthService {

    static final String INVALID_CREDENTIALS = "Invalid credentials";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CitizenAccountRepository citizens;
    private final AgentAccountRepository agents;
    private final AuthSessionRepository sessions;
    private final AuthProperties properties;
    private final Clock clock;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    /** Compared against when the account does not exist, so an unknown login takes as long as a wrong password. */
    private final String dummyHash = passwordEncoder.encode("not-a-real-password");

    public AuthService(
            CitizenAccountRepository citizens,
            AgentAccountRepository agents,
            AuthSessionRepository sessions,
            AuthProperties properties,
            Clock clock) {
        this.citizens = citizens;
        this.agents = agents;
        this.sessions = sessions;
        this.properties = properties;
        this.clock = clock;
    }

    /** A new session: the raw token goes into the cookie, only its hash is stored. */
    public record LoginResult(String token, AuthenticatedUser user) {
    }

    @Transactional
    public CitizenAccount registerCitizen(String email, String fullName, String password) {
        String normalizedEmail = normalizeEmail(email);
        if (citizens.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account already exists for this email");
        }
        try {
            return citizens.saveAndFlush(new CitizenAccount(normalizedEmail, fullName.trim(), passwordEncoder.encode(password)));
        } catch (DataIntegrityViolationException exception) {
            // two sign-ups with the same email at the same moment: the unique constraint decides
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account already exists for this email");
        }
    }

    @Transactional
    public LoginResult loginCitizen(String email, String password) {
        Optional<CitizenAccount> account = citizens.findByEmail(normalizeEmail(email));
        if (!passwordMatches(password, account.map(CitizenAccount::getPasswordHash))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS);
        }
        CitizenAccount citizen = account.get();
        return openSession(Role.CITIZEN, citizen.getId(), citizen.getFullName());
    }

    @Transactional
    public LoginResult loginAgent(String username, String password) {
        Optional<AgentAccount> account = agents.findByUsername(username == null ? "" : username.trim());
        if (!passwordMatches(password, account.map(AgentAccount::getPasswordHash))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS);
        }
        AgentAccount agent = account.get();
        return openSession(Role.AGENT, agent.getId(), agent.getFullName());
    }

    @Transactional
    public AgentAccount createAgentIfMissing(String username, String fullName, String password) {
        return agents.findByUsername(username.trim()).orElseGet(() -> agents.save(
                new AgentAccount(username.trim(), fullName.trim(), passwordEncoder.encode(password))));
    }

    /** The user behind a token, only if the session exists, has not expired and belongs to the expected space. */
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> resolve(String token, Role expectedRole) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return sessions.findById(hash(token))
                .filter(session -> session.getRole() == expectedRole)
                .filter(session -> session.getExpiresAt().isAfter(now))
                .map(session -> new AuthenticatedUser(session.getAccountId(), session.getRole(), session.getDisplayName()));
    }

    @Transactional
    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            sessions.deleteById(hash(token));
        }
    }

    private LoginResult openSession(Role role, UUID accountId, String displayName) {
        Instant now = clock.instant();
        sessions.deleteExpired(now);
        String token = newToken();
        sessions.save(new AuthSession(hash(token), role, accountId, displayName, now, now.plus(properties.sessionTtl())));
        return new LoginResult(token, new AuthenticatedUser(accountId, role, displayName));
    }

    private boolean passwordMatches(String password, Optional<String> storedHash) {
        String candidate = password == null ? "" : password;
        boolean matches = passwordEncoder.matches(candidate, storedHash.orElse(dummyHash));
        return storedHash.isPresent() && matches;
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
