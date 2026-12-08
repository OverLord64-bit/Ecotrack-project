package com.ecotrack.report.auth;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * The citizen space ({@code /api/v1/citizen/**}) and the agent space ({@code /api/v1/agent/**}) each require their
 * own session. Only the login endpoints (and citizen sign-up) are open.
 */
@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class AuthWebConfiguration implements WebMvcConfigurer {

    private final AuthService authService;
    private final SessionCookies cookies;

    public AuthWebConfiguration(AuthService authService, SessionCookies cookies) {
        this.authService = authService;
        this.cookies = cookies;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SessionInterceptor(Role.CITIZEN, authService, cookies))
                .addPathPatterns(SessionCookies.CITIZEN_PATH + "/**")
                .excludePathPatterns(
                        SessionCookies.CITIZEN_PATH + "/auth/login",
                        SessionCookies.CITIZEN_PATH + "/auth/register",
                        SessionCookies.CITIZEN_PATH + "/auth/logout");

        registry.addInterceptor(new SessionInterceptor(Role.AGENT, authService, cookies))
                .addPathPatterns(SessionCookies.AGENT_PATH + "/**")
                .excludePathPatterns(
                        SessionCookies.AGENT_PATH + "/auth/login",
                        SessionCookies.AGENT_PATH + "/auth/logout");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new AuthenticatedUserArgumentResolver());
    }
}
