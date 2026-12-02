package com.ecotrack.report.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "report_history")
public class ReportHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false)
    private Report report;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", length = 30)
    private ReportStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 30)
    private ReportStatus newStatus;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @Column(name = "changed_by", nullable = false, length = 50)
    private String changedBy;

    @Column(columnDefinition = "TEXT")
    private String comment;

    protected ReportHistory() {
    }

    public ReportHistory(
            Report report,
            ReportStatus oldStatus,
            ReportStatus newStatus,
            String changedBy,
            String comment
    ) {
        this.report = report;
        this.oldStatus = oldStatus;
        this.newStatus = newStatus;
        this.changedAt = Instant.now();
        this.changedBy = changedBy;
        this.comment = comment;
    }

    public UUID getId() {
        return id;
    }

    public Report getReport() {
        return report;
    }

    public ReportStatus getOldStatus() {
        return oldStatus;
    }

    public ReportStatus getNewStatus() {
        return newStatus;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public String getChangedBy() {
        return changedBy;
    }

    public String getComment() {
        return comment;
    }
}