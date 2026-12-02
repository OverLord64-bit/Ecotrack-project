package com.ecotrack.report.web.dto;

import com.ecotrack.report.domain.ReportHistory;
import com.ecotrack.report.domain.ReportStatus;

import java.time.Instant;
import java.util.UUID;

public record ReportHistoryResponse(
        UUID id,
        UUID reportId,
        ReportStatus oldStatus,
        ReportStatus newStatus,
        Instant changedAt,
        String changedBy,
        String comment
) {
    public static ReportHistoryResponse fromEntity(ReportHistory history) {
        return new ReportHistoryResponse(
                history.getId(),
                history.getReport().getId(),
                history.getOldStatus(),
                history.getNewStatus(),
                history.getChangedAt(),
                history.getChangedBy(),
                history.getComment()
        );
    }
}