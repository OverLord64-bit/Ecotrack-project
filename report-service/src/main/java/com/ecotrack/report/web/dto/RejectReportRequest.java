package com.ecotrack.report.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectReportRequest(
        @NotBlank(message = "A rejection comment is required")
        @Size(max = 1000, message = "The comment must not exceed 1000 characters")
        String comment
) {}