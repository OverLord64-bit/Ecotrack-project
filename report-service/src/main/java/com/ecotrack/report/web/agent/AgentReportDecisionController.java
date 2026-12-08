package com.ecotrack.report.web.agent;

import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.service.ReportDecisionService;
import com.ecotrack.report.web.dto.PlanReportRequest;
import com.ecotrack.report.web.dto.RejectReportRequest;
import com.ecotrack.report.web.dto.ReportResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agent/reports")
public class AgentReportDecisionController {

    private final ReportDecisionService decisionService;

    public AgentReportDecisionController(ReportDecisionService decisionService) {
        this.decisionService = decisionService;
    }

    @PostMapping("/{id}/validate")
    public ReportResponse validate(
            @PathVariable UUID id,
            @Valid @RequestBody PlanReportRequest request) {

        Priority priority = request.priority() == null
                ? Priority.PRIORITY_NORMAL
                : request.priority();

        Report report = decisionService.validate(
                id,
                request.scheduledFor(),
                priority
        );

        return ReportResponse.fromEntity(report);
    }

    @PostMapping("/{id}/reject")
    public ReportResponse reject(
            @PathVariable UUID id,
            @Valid @RequestBody RejectReportRequest request) {

        Report report = decisionService.reject(id, request.comment());

        return ReportResponse.fromEntity(report);
    }
}