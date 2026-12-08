package com.ecotrack.report.auth;

import java.util.UUID;

/** Who is calling, resolved from the session cookie of the space being accessed. */
public record AuthenticatedUser(UUID accountId, Role role, String displayName) {
}
