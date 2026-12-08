package com.ecotrack.report.web.citizen;

import com.ecotrack.report.domain.CitizenStage;

import java.time.Instant;
import java.util.List;

/**
 * One report of the citizen with its progress: the stages reached so far (with their time only) and, once a
 * collection is scheduled, when it is expected.
 */
public record CitizenReportDetailResponse(
        CitizenReportResponse report,
        List<ProgressStep> progress,
        Instant collectionScheduledFor
) {
    public record ProgressStep(CitizenStage stage, Instant reachedAt) {}
}
