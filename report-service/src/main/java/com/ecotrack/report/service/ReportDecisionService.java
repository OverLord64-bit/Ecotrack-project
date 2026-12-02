package com.ecotrack.report.service;

import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.repo.ReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@Service
public class ReportDecisionService {

    private final ReportRepository reportRepository;
    private final PlanningWorkflow planningWorkflow;
    private final ReportStatusUpdater statusUpdater;

    public ReportDecisionService(
            ReportRepository reportRepository,
            PlanningWorkflow planningWorkflow,
            ReportStatusUpdater statusUpdater) {
        this.reportRepository = reportRepository;
        this.planningWorkflow = planningWorkflow;
        this.statusUpdater = statusUpdater;
    }

    public Report validate(
            UUID reportId,
            Instant scheduledFor,
            Priority priority) {

        Report report = findReport(reportId);
        ensureCanBeReviewed(report);

        return planningWorkflow.planCollection(
                reportId,
                scheduledFor,
                priority
        );
    }

    public Report reject(UUID reportId, String comment) {
        Report report = findReport(reportId);
        ensureCanBeReviewed(report);

        if (comment == null || comment.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A rejection comment is required"
            );
        }

        return statusUpdater.updateStatus(
                report,
                ReportStatus.REJECTED,
                comment.trim(),
                "AGENT"
        );
    }

    private Report findReport(UUID id) {
        return reportRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Report not found: " + id
                ));
    }

    private void ensureCanBeReviewed(Report report) {
        if (report.getStatus() != ReportStatus.SUBMITTED
                && report.getStatus() != ReportStatus.PENDING_PLANNING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only submitted or pending reports can be reviewed"
            );
        }
    }
}