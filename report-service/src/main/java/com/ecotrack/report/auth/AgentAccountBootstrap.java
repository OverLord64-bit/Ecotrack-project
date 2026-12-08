package com.ecotrack.report.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Agents cannot sign up from the web. The operator provisions the first agent account through environment variables
 * (AGENT_USERNAME / AGENT_PASSWORD / AGENT_FULL_NAME); it is created once, and never overwritten afterwards.
 */
@Component
public class AgentAccountBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AgentAccountBootstrap.class);

    private final AuthService authService;
    private final AuthProperties properties;

    public AgentAccountBootstrap(AuthService authService, AuthProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        AuthProperties.BootstrapAgent agent = properties.agent();
        if (isBlank(agent.username()) || isBlank(agent.password())) {
            log.info("No bootstrap agent configured (AGENT_USERNAME / AGENT_PASSWORD)");
            return;
        }
        String fullName = isBlank(agent.fullName()) ? agent.username() : agent.fullName();
        authService.createAgentIfMissing(agent.username(), fullName, agent.password());
        log.info("Agent account '{}' is available", agent.username().trim());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
