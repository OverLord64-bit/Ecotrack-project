package com.ecotrack.report.web.agent;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.service.PhotoStorageService;
import com.ecotrack.report.service.ReportService;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Agents can look at the photo of any report. Uploading is done by the citizen, from the citizen space. */
@RestController
@RequestMapping("/api/v1/agent/reports")
public class AgentReportPhotoController {

    private final ReportService reportService;
    private final PhotoStorageService photoStorage;

    public AgentReportPhotoController(ReportService reportService, PhotoStorageService photoStorage) {
        this.reportService = reportService;
        this.photoStorage = photoStorage;
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> getPhoto(@PathVariable UUID id) {
        Report report = reportService.findById(id);
        return photoStorage.download(report);
    }
}
