package com.ecotrack.report.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Login settings for both spaces.
 *
 * @param sessionTtl   how long a login stays valid
 * @param cookieSecure set to true when the site is served over HTTPS
 * @param agent        the agent account created at startup when it does not exist yet (agents cannot self-register)
 */
@ConfigurationProperties(prefix = "ecotrack.auth")
public record AuthProperties(Duration sessionTtl, boolean cookieSecure, BootstrapAgent agent) {

    public AuthProperties {
        if (sessionTtl == null || sessionTtl.isNegative() || sessionTtl.isZero()) {
            sessionTtl = Duration.ofHours(8);
        }
        if (agent == null) {
            agent = new BootstrapAgent(null, null, null);
        }
    }

    public record BootstrapAgent(String username, String password, String fullName) {
    }
}
