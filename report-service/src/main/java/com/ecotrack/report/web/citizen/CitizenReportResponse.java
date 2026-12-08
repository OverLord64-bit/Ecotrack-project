package com.ecotrack.report.web.citizen;

import com.ecotrack.report.domain.CitizenStage;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.WasteCategory;

import java.time.Instant;
import java.util.UUID;

/**
 * What a citizen sees of one of their reports: what they submitted, and how far the collection has got.
 * No agent-side data (rejection comments, who changed what, collection ids, priority, municipal transmission, ...).
 */
public record CitizenReportResponse(
        UUID id,
        String description,
        WasteCategory wasteCategory,
        Double latitude,
        Double longitude,
        String address,
        String photoUrl,
        CitizenStage stage,
        Instant createdAt,
        Instant updatedAt,
        Instant collectedAt
) {
    public static CitizenReportResponse fromEntity(Report report) {
        boolean hasPhoto = report.getPhotoUrl() != null && !report.getPhotoUrl().isBlank();
        return new CitizenReportResponse(
                report.getId(),
                report.getDescription(),
                report.getWasteCategory(),
                report.getLatitude(),
                report.getLongitude(),
                report.getAddress(),
                hasPhoto ? "/api/v1/citizen/reports/" + report.getId() + "/photo" : null,
                CitizenStage.of(report.getStatus()),
                report.getCreatedAt(),
                report.getUpdatedAt(),
                report.getResolvedAt()
        );
    }
}
