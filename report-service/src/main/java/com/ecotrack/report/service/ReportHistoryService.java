package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportHistory;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.repo.ReportHistoryRepository;
import com.ecotrack.report.repo.ReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ReportHistoryService {

    private final ReportHistoryRepository historyRepository;
    private final ReportRepository reportRepository;

    public ReportHistoryService(
            ReportHistoryRepository historyRepository,
            ReportRepository reportRepository) {
        this.historyRepository = historyRepository;
        this.reportRepository = reportRepository;
    }

    @Transactional(readOnly = true)
    public List<ReportHistory> findByReportId(UUID reportId) {
        if (!reportRepository.existsById(reportId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Report not found: " + reportId
            );
        }

        return historyRepository.findByReport_IdOrderByChangedAtDesc(reportId);
    }

    @Transactional
    public ReportHistory recordStatusChange(
            Report report,
            ReportStatus oldStatus,
            ReportStatus newStatus,
            String changedBy,
            String comment) {

        if (oldStatus == newStatus) {
            return null;
        }

        String author = changedBy == null || changedBy.isBlank()
                ? "SYSTEM"
                : changedBy.trim();

        return historyRepository.save(
                new ReportHistory(
                        report,
                        oldStatus,
                        newStatus,
                        author,
                        comment
                )
        );
    }
}
