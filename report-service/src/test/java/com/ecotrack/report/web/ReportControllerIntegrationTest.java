package com.ecotrack.report.web;

import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.service.PlanningWorkflow;
import com.ecotrack.report.service.ReportService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReportController.class)
@AutoConfigureMockMvc
class ReportControllerIntegrationTest {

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

        mockMvc.perform(post("/api/v1/reports/{id}/plan", REPORT_ID)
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
        mockMvc.perform(post("/api/v1/reports/{id}/plan", REPORT_ID)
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
        mockMvc.perform(post("/api/v1/reports/{id}/plan", REPORT_ID)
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
        mockMvc.perform(post("/api/v1/reports/{id}/plan", REPORT_ID)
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
        mockMvc.perform(post("/api/v1/reports/not-a-uuid/plan")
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

        mockMvc.perform(get("/api/v1/reports/{id}", REPORT_ID))
                .andExpect(status().isNotFound());
    }
}
