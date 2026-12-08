package com.ecotrack.report.web.citizen;

import com.ecotrack.report.auth.AuthService;
import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.auth.Role;
import com.ecotrack.report.auth.SessionCookies;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportHistory;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.repo.ReportHistoryRepository;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.service.PhotoStorageService;
import com.ecotrack.report.service.ReportEventStream;
import com.ecotrack.report.service.ReportService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CitizenReportController.class)
@Import({SessionCookies.class, CitizenProgressService.class})
class CitizenReportControllerTest {

    private static final UUID CITIZEN_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID REPORT_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Cookie CITIZEN_SESSION = new Cookie(SessionCookies.CITIZEN_COOKIE, "citizen-token");

    @Autowired
    private MockMvc mockMvc;

    @MockBean private ReportService reportService;
    @MockBean private ReportRepository reportRepository;
    @MockBean private ReportHistoryRepository historyRepository;
    @MockBean private PhotoStorageService photoStorage;
    @MockBean private ReportEventStream eventStream;
    @MockBean private CollectionClient collectionClient;
    @MockBean private AuthService authService;

    @BeforeEach
    void signInCitizen() {
        when(authService.resolve("citizen-token", Role.CITIZEN)).thenReturn(Optional.of(
                new AuthenticatedUser(CITIZEN_ID, Role.CITIZEN, "Amina Citizen")));
    }

    @Test
    void requiresACitizenSession() throws Exception {
        mockMvc.perform(get("/api/v1/citizen/reports"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesAnAgentSessionInTheCitizenSpace() throws Exception {
        when(authService.resolve("agent-token", Role.CITIZEN)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/citizen/reports")
                        .cookie(new Cookie(SessionCookies.AGENT_COOKIE, "agent-token")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/citizen/reports")
                        .cookie(new Cookie(SessionCookies.CITIZEN_COOKIE, "agent-token")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anotherCitizensReportIsNotFound() throws Exception {
        when(reportService.findOwnedBy(REPORT_ID, CITIZEN_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found: " + REPORT_ID));

        mockMvc.perform(get("/api/v1/citizen/reports/{id}", REPORT_ID).cookie(CITIZEN_SESSION))
                .andExpect(status().isNotFound());
    }

    @Test
    void reportDetailShowsProgressButNoAgentData() throws Exception {
        Report report = report(ReportStatus.REJECTED);
        report.setCollectionId("collection-1");
        report.setTransmissionStatus(TransmissionStatus.TRANSMITTED);
        report.setTransmissionReference("MUN-1");
        when(reportService.findOwnedBy(REPORT_ID, CITIZEN_ID)).thenReturn(report);
        ReportHistory created = new ReportHistory(report, null, ReportStatus.SUBMITTED, "SYSTEM", "Report created");
        ReflectionTestUtils.setField(created, "changedAt", Instant.parse("2026-12-01T09:00:00Z"));
        ReportHistory rejected = new ReportHistory(report, ReportStatus.SUBMITTED, ReportStatus.REJECTED, "AGENT", "duplicate, ignore");
        ReflectionTestUtils.setField(rejected, "changedAt", Instant.parse("2026-12-01T10:00:00Z"));
        when(historyRepository.findByReport_IdOrderByChangedAtDesc(REPORT_ID)).thenReturn(List.of(rejected, created));

        mockMvc.perform(get("/api/v1/citizen/reports/{id}", REPORT_ID).cookie(CITIZEN_SESSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.stage").value("CLOSED"))
                .andExpect(jsonPath("$.progress.length()").value(2))
                .andExpect(jsonPath("$.progress[0].stage").value("RECEIVED"))
                .andExpect(jsonPath("$.progress[1].stage").value("CLOSED"))
                // nothing from the agents' side reaches the citizen
                .andExpect(jsonPath("$.report.status").doesNotExist())
                .andExpect(jsonPath("$.report.collectionId").doesNotExist())
                .andExpect(jsonPath("$.report.transmissionStatus").doesNotExist())
                .andExpect(jsonPath("$.report.transmissionReference").doesNotExist())
                .andExpect(jsonPath("$.report.reporterName").doesNotExist())
                .andExpect(jsonPath("$.progress[1].comment").doesNotExist())
                .andExpect(jsonPath("$.progress[1].changedBy").doesNotExist());
    }

    @Test
    void createdReportBelongsToTheSignedInCitizen() throws Exception {
        when(reportService.create(any(), eq(CITIZEN_ID), eq("Amina Citizen"))).thenReturn(report(ReportStatus.SUBMITTED));

        mockMvc.perform(post("/api/v1/citizen/reports")
                        .cookie(CITIZEN_SESSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"pile of tyres","wasteCategory":"BULKY","latitude":36.8,"longitude":10.18}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stage").value("RECEIVED"));

        verify(reportService).create(any(), eq(CITIZEN_ID), eq("Amina Citizen"));
    }

    @Test
    void cannotUploadAPhotoToSomeoneElsesReport() throws Exception {
        when(reportService.findOwnedBy(REPORT_ID, CITIZEN_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found: " + REPORT_ID));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/citizen/reports/{id}/photo", REPORT_ID)
                        .file(new org.springframework.mock.web.MockMultipartFile("file", "p.png", "image/png", new byte[]{1}))
                        .cookie(CITIZEN_SESSION))
                .andExpect(status().isNotFound());

        verify(photoStorage, never()).store(any(), any());
    }

    private static Report report(ReportStatus status) {
        Report report = new Report("Amina Citizen", "pile of tyres", WasteCategory.BULKY, 36.8, 10.18, "1 Test Street");
        ReflectionTestUtils.setField(report, "id", REPORT_ID);
        report.setCitizenId(CITIZEN_ID);
        report.setStatus(status);
        return report;
    }
}
