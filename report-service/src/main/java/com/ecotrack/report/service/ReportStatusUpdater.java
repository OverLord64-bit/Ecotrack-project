package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.repo.ReportRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportStatusUpdater {

    private final ReportRepository reportRepository;
    private final ReportHistoryService historyService;
    private final ReportEventStream eventStream;

    public ReportStatusUpdater(
            ReportRepository reportRepository,
            ReportHistoryService historyService) {
        this(reportRepository, historyService, null);
    }

    @Autowired
    public ReportStatusUpdater(
            ReportRepository reportRepository,
            ReportHistoryService historyService,
            ReportEventStream eventStream) {
        this.reportRepository = reportRepository;
        this.historyService = historyService;
        this.eventStream = eventStream;
    }

    @Transactional
    public Report updateStatus(
            Report report,
            ReportStatus newStatus,
            String comment) {
        return updateStatus(report, newStatus, comment, "SYSTEM");
    }

    @Transactional
    public Report updateStatus(
            Report report,
            ReportStatus newStatus,
            String comment,
            String changedBy) {

        ReportStatus oldStatus = report.getStatus();

        if (oldStatus == newStatus) {
            return report;
        }

        report.setStatus(newStatus);

        Report savedReport = reportRepository.save(report);

        if (historyService != null) {
            historyService.recordStatusChange(
                    savedReport,
                    oldStatus,
                    newStatus,
                    changedBy,
                    comment
            );
        }

        if (eventStream != null) {
            eventStream.publish(savedReport);
        }

        return savedReport;
    }
}