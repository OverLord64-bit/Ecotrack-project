package com.ecotrack.report.web.citizen;

import com.ecotrack.contracts.collection.v1.CollectionInfo;
import com.ecotrack.contracts.collection.v1.GetCollectionRequest;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.CitizenStage;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportHistory;
import com.ecotrack.report.repo.ReportHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Builds the citizen's view of a report's progress from the internal history, keeping only stages and times. */
@Service
public class CitizenProgressService {

    private static final Logger log = LoggerFactory.getLogger(CitizenProgressService.class);

    private final ReportHistoryRepository historyRepository;
    private final CollectionClient collectionClient;

    public CitizenProgressService(ReportHistoryRepository historyRepository, CollectionClient collectionClient) {
        this.historyRepository = historyRepository;
        this.collectionClient = collectionClient;
    }

    @Transactional(readOnly = true)
    public CitizenReportDetailResponse detail(Report report) {
        return new CitizenReportDetailResponse(
                CitizenReportResponse.fromEntity(report),
                progress(report),
                scheduledFor(report)
        );
    }

    List<CitizenReportDetailResponse.ProgressStep> progress(Report report) {
        // oldest first (reverse, then a stable sort, so entries with the same timestamp keep their real order)
        List<ReportHistory> history = new ArrayList<>(historyRepository.findByReport_IdOrderByChangedAtDesc(report.getId()));
        Collections.reverse(history);
        history.sort(Comparator.comparing(ReportHistory::getChangedAt));

        List<CitizenReportDetailResponse.ProgressStep> steps = new ArrayList<>();
        for (ReportHistory entry : history) {
            CitizenStage stage = CitizenStage.of(entry.getNewStatus());
            if (steps.isEmpty() || steps.get(steps.size() - 1).stage() != stage) {
                steps.add(new CitizenReportDetailResponse.ProgressStep(stage, entry.getChangedAt()));
            }
        }
        if (steps.isEmpty()) {
            steps.add(new CitizenReportDetailResponse.ProgressStep(CitizenStage.of(report.getStatus()), report.getCreatedAt()));
        }
        return steps;
    }

    /** When the collection is expected; null if none is scheduled or the collection service cannot answer now. */
    private Instant scheduledFor(Report report) {
        CitizenStage stage = CitizenStage.of(report.getStatus());
        if (stage != CitizenStage.SCHEDULED && stage != CitizenStage.IN_PROGRESS) {
            return null;
        }
        if (report.getCollectionId() == null || report.getCollectionId().isBlank()) {
            return null;
        }
        try {
            CollectionInfo info = collectionClient.getCollection(
                    GetCollectionRequest.newBuilder().setCollectionId(report.getCollectionId()).build());
            return info.hasScheduledFor()
                    ? Instant.ofEpochSecond(info.getScheduledFor().getSeconds(), info.getScheduledFor().getNanos())
                    : null;
        } catch (RuntimeException exception) {
            log.debug("Scheduled date unavailable for report {}: {}", report.getId(), exception.getMessage());
            return null;
        }
    }
}
