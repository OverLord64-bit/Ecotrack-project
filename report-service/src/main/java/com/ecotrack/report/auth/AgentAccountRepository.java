package com.ecotrack.report.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AgentAccountRepository extends JpaRepository<AgentAccount, UUID> {
    Optional<AgentAccount> findByUsername(String username);
    boolean existsByUsername(String username);
}
