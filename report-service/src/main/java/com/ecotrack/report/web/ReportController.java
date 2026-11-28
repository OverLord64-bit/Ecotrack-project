package com.ecotrack.report.web;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.service.PlanningWorkflow;
import com.ecotrack.report.service.ReportService;
import com.ecotrack.report.web.dto.CreateReportRequest;
import com.ecotrack.report.web.dto.PlanReportRequest;
import com.ecotrack.report.web.dto.ReportPageResponse;
import com.ecotrack.report.web.dto.ReportResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;
    private final PlanningWorkflow planningWorkflow;

    public ReportController(
            ReportService reportService,
            PlanningWorkflow planningWorkflow) {
        this.reportService = reportService;
        this.planningWorkflow = planningWorkflow;
    }

    @GetMapping
    public ReportPageResponse findAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size
    ) {
        Pageable pageable = PageRequest.of(page, size);
        Page<ReportResponse> reports = reportService.findAll(pageable)
                .map(ReportResponse::fromEntity);

        return ReportPageResponse.fromPage(reports);
    }

    @GetMapping("/{id}")
    public ReportResponse findById(@PathVariable UUID id) {
        Report report = reportService.findById(id);
        return ReportResponse.fromEntity(report);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse create(@Valid @RequestBody CreateReportRequest request) {
        Report report = reportService.create(request);
        return ReportResponse.fromEntity(report);
    }

    @PostMapping("/{id}/plan")
    public ReportResponse planCollection(
            @PathVariable UUID id,
            @Valid @RequestBody PlanReportRequest request) {

        Report report = planningWorkflow.planCollection(
                id,
                request.scheduledFor(),
                request.priority()
        );

        return ReportResponse.fromEntity(report);
    }
}