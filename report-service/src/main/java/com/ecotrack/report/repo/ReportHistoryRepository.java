package com.ecotrack.report.repo;

import com.ecotrack.report.domain.ReportHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReportHistoryRepository
        extends JpaRepository<ReportHistory, UUID> {

    List<ReportHistory> findByReport_IdOrderByChangedAtDesc(UUID reportId);
}