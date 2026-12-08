package com.ecotrack.report.web.agent;

import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.common.GlobalExceptionHandler;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.service.PlanningWorkflow;
import com.ecotrack.report.service.ReportService;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgentReportControllerTest {

    private static final UUID REPORT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private MockMvc mockMvc;
    private FakePlanningWorkflow planningWorkflow;

    @BeforeEach
    void setUp() {
        FakeReportService reportService = new FakeReportService();
        planningWorkflow = new FakePlanningWorkflow();

        AgentReportController controller = new AgentReportController(
                reportService,
                planningWorkflow
        );

        mockMvc = MockMvcBuilders
                .standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldPlanCollectionWithValidRequest() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .contentType("application/json")
                        .content("""
                                {
                                  "scheduledFor": "2099-12-01T09:00:00Z",
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isOk())

                .andExpect(jsonPath("$.status").value("PLANNED"));

        assertEquals(REPORT_ID, planningWorkflow.lastReportId);
        assertEquals(
                Instant.parse("2099-12-01T09:00:00Z"),
                planningWorkflow.lastScheduledFor
        );
        assertEquals(
                Priority.PRIORITY_NORMAL,
                planningWorkflow.lastPriority
        );
    }

    @Test
    void shouldRejectPastScheduledDate() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .contentType("application/json")
                        .content("""
                                {
                                  "scheduledFor": "2000-01-01T09:00:00Z",
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        assertEquals(null, planningWorkflow.lastReportId);
    }

    @Test
    void shouldRejectMissingPriority() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .contentType("application/json")
                        .content("""
                                {
                                  "scheduledFor": "2099-12-01T09:00:00Z"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        assertEquals(null, planningWorkflow.lastReportId);
    }

    @Test
    void shouldRejectMissingScheduledDate() throws Exception {
        mockMvc.perform(post("/api/v1/agent/reports/{id}/plan", REPORT_ID)
                        .contentType("application/json")
                        .content("""
                                {
                                  "priority": "PRIORITY_NORMAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        assertEquals(null, planningWorkflow.lastReportId);
    }

    private static class FakeReportService extends ReportService {

        FakeReportService() {
            super((ReportRepository) null);
        }
    }

    private static class FakePlanningWorkflow extends PlanningWorkflow {

        private UUID lastReportId;
        private Instant lastScheduledFor;
        private Priority lastPriority;

        FakePlanningWorkflow() {
            super(
                    null,
                    null,
                    Clock.systemUTC(),
                    CircuitBreakerRegistry.ofDefaults(),
                    null
            );
        }

        @Override
        public Report planCollection(
                UUID reportId,
                Instant scheduledFor,
                Priority priority) {

            lastReportId = reportId;
            lastScheduledFor = scheduledFor;
            lastPriority = priority;

            Report report = new Report(
                    "Test reporter",
                    "Collection planning test",
                    WasteCategory.values()[0],
                    35.7643,
                    10.8113,
                    "Monastir, Tunisia"
            );

            report.setStatus(ReportStatus.PLANNED);
            report.setCollectionId("collection-test-001");

            return report;
        }
    }
}