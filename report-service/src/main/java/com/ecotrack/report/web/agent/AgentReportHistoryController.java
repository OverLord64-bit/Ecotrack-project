package com.ecotrack.report.web.agent;

import com.ecotrack.report.service.ReportHistoryService;
import com.ecotrack.report.web.dto.ReportHistoryResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agent/reports")
public class AgentReportHistoryController {

    private final ReportHistoryService historyService;

    public AgentReportHistoryController(ReportHistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping("/{id}/history")
    public List<ReportHistoryResponse> findHistory(@PathVariable UUID id) {
        return historyService.findByReportId(id)
                .stream()
                .map(ReportHistoryResponse::fromEntity)
                .toList();
    }
}