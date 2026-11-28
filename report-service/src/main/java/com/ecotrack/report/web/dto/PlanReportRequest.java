package com.ecotrack.report.web.dto;

import com.ecotrack.contracts.collection.v1.Priority;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record PlanReportRequest(

        @NotNull(message = "Scheduled date is required")
        @Future(message = "Scheduled date must be in the future")
        Instant scheduledFor,

        @NotNull(message = "Collection priority is required")
        Priority priority

) {}