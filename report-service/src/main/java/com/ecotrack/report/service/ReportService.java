package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.web.dto.CreateReportRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class ReportService {

    private final ReportRepository reportRepository;
    private final ReportHistoryService historyService;
    private final ReportEventStream eventStream;

    public ReportService(ReportRepository reportRepository) {
        this(reportRepository, null, null);
    }

    public ReportService(
            ReportRepository reportRepository,
            ReportHistoryService historyService) {
        this(reportRepository, historyService, null);
    }

    @Autowired
    public ReportService(
            ReportRepository reportRepository,
            ReportHistoryService historyService,
            ReportEventStream eventStream) {
        this.reportRepository = reportRepository;
        this.historyService = historyService;
        this.eventStream = eventStream;
    }

    /** A report submitted by a signed-in citizen: it is owned by that account and carries the account's name. */
    @Transactional
    public Report create(CreateReportRequest request, UUID citizenId, String reporterName) {
        Report report = new Report(
                reporterName,
                request.description(),
                request.wasteCategory(),
                request.latitude(),
                request.longitude(),
                request.address()
        );
        report.setCitizenId(citizenId);

        Report savedReport = reportRepository.save(report);

        if (historyService != null) {
            historyService.recordStatusChange(
                    savedReport,
                    null,
                    savedReport.getStatus(),
                    "SYSTEM",
                    "Report created"
            );
        }

        if (eventStream != null) {
            eventStream.publish(savedReport);
        }

        return savedReport;
    }

    public Page<Report> findAll(Pageable pageable) {
        return reportRepository.findAll(pageable);
    }

    public Page<Report> findByCitizen(UUID citizenId, Pageable pageable) {
        return reportRepository.findByCitizenIdOrderByCreatedAtDesc(citizenId, pageable);
    }

    /** 404 (not 403) when the report belongs to someone else, so citizens cannot probe other people's report ids. */
    public Report findOwnedBy(UUID id, UUID citizenId) {
        return reportRepository.findByIdAndCitizenId(id, citizenId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Report not found: " + id
                ));
    }

    public Report findById(UUID id) {
        return reportRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Report not found: " + id
                ));
    }
}