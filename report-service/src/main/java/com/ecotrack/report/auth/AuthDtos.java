package com.ecotrack.report.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Request and response bodies of the two login APIs. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record CitizenRegisterRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email is not valid")
            @Size(max = 254, message = "Email must not exceed 254 characters")
            String email,

            @NotBlank(message = "Full name is required")
            @Size(max = 150, message = "Full name must not exceed 150 characters")
            String fullName,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
            String password
    ) {}

    public record CitizenLoginRequest(
            @NotBlank(message = "Email is required") String email,
            @NotBlank(message = "Password is required") String password
    ) {}

    public record AgentLoginRequest(
            @NotBlank(message = "Username is required") String username,
            @NotBlank(message = "Password is required") String password
    ) {}

    /** What the front end needs to know about the signed-in user; nothing else is exposed. */
    public record MeResponse(UUID id, String displayName, Role role) {
        public static MeResponse of(AuthenticatedUser user) {
            return new MeResponse(user.accountId(), user.displayName(), user.role());
        }
    }
}
