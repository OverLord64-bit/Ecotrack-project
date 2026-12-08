package com.ecotrack.report.web.agent;

import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.auth.AuthService;
import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.auth.Role;
import com.ecotrack.report.auth.SessionCookies;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.service.PlanningWorkflow;
import com.ecotrack.report.service.ReportService;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AgentReportController.class)
@AutoConfigureMockMvc
@Import(SessionCookies.class)
class AgentReportControllerIntegrationTest {

    private static final Cookie AGENT_SESSION =
            new Cookie(SessionCookies.AGENT_COOKIE, "agent-token");

    private static final UUID REPORT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private static final Instant SCHEDULED_FOR =
            Instant.parse("2099-12-01T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ReportService reportService;

    @MockBean
    private PlanningWorkflow planningWorkflow;

    @MockBean
    private AuthService authService;

    @BeforeEach
    void signInAgent() {
        when(authService.resolve("agent-token", Role.AGENT)).thenReturn(Optional.of(
                new AuthenticatedUser(UUID.randomUUID(), Role.AGENT, "Agent")));
    }

    @Test
    void shouldRequireAnAgentSession() throws Exception {
        mockMvc.perform(get("/api/v1/agent/reports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void shouldRefuseACitizenSessionInTheAgentSpace() throws Exception {
        // a citizen cookie (even replayed under the agent cookie name) is not an agent session
        when(authService.resolve("citizen-token", Role.AGENT)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/agent/reports")
                        .cookie(new Cookie(SessionCookies.CITIZEN_COOKIE, "citizen-token")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/agent/reports")
                        .cookie(new Cookie(SessionCookies.AGENT_COOKIE, "citizen-token")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldPlanCollectionWithValidRequest() throws Exception {
        Report report = new Report(
                "Test reporter",
                "Collection planning integration test",
                WasteCategory.values()[0],
                35.7643,
                10.8113,
                "Monastir, Tunisia"
        );

        report.setStatus(ReportStatus.PLANNED);
        report.setCollectionId("collection-test-001");

        when(planningWorkflow.planCollection(
                eq(REPORT_ID),
                eq(SCHEDULED_FOR),
                eq(Priority.PRIORITY_NORMAL)
        )).thenReturn(report);

        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .cookie(AGENT_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "scheduledFor": "2099-12-01T09:00:00Z",
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLANNED"))
                .andExpect(jsonPath("$.collectionId")
                        .value("collection-test-001"));
    }

    @Test
    void shouldRejectPastScheduledDate() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .cookie(AGENT_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "scheduledFor": "2000-01-01T09:00:00Z",
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Validation failed"));
    }

    @Test
    void shouldRejectMissingScheduledDate() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .cookie(AGENT_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Validation failed"));
    }

    @Test
    void shouldRejectMissingPriority() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .cookie(AGENT_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "scheduledFor": "2099-12-01T09:00:00Z"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Validation failed"));
    }

    @Test
    void shouldRejectInvalidReportId() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/not-a-uuid/plan")
                        .cookie(AGENT_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "scheduledFor": "2099-12-01T09:00:00Z",
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for parameter: id"));
    }

    @Test
    void shouldReturnNotFoundWhenReportDoesNotExist() throws Exception {
        when(reportService.findById(REPORT_ID))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Report not found: " + REPORT_ID
                ));

        mockMvc.perform(get("/api/v1/agent/reports/{id}", REPORT_ID).cookie(AGENT_SESSION))
                .andExpect(status().isNotFound());
    }
}
