package com.ecotrack.report.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CitizenAccountRepository extends JpaRepository<CitizenAccount, UUID> {
    Optional<CitizenAccount> findByEmail(String email);
    boolean existsByEmail(String email);
}
