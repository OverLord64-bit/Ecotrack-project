package com.ecotrack.report.web.dto;

import com.ecotrack.contracts.collection.v1.CollectionInfo;

import java.time.Instant;

public record CollectionInfoResponse(
        String id,
        String reportId,
        String address,
        String status,
        String priority,
        Instant scheduledFor,
        Instant createdAt,
        Instant updatedAt
) {

    public static CollectionInfoResponse fromProto(CollectionInfo info) {
        return new CollectionInfoResponse(
                info.getId(),
                info.getReportId(),
                info.getAddress(),
                info.getStatus().name().replace("COLLECTION_STATUS_", ""),
                info.getPriority().name().replace("PRIORITY_", ""),
                info.hasScheduledFor()
                        ? Instant.ofEpochSecond(
                                info.getScheduledFor().getSeconds(),
                                info.getScheduledFor().getNanos())
                        : null,
                info.hasCreatedAt()
                        ? Instant.ofEpochSecond(
                                info.getCreatedAt().getSeconds(),
                                info.getCreatedAt().getNanos())
                        : null,
                info.hasUpdatedAt()
                        ? Instant.ofEpochSecond(
                                info.getUpdatedAt().getSeconds(),
                                info.getUpdatedAt().getNanos())
                        : null
        );
    }
}