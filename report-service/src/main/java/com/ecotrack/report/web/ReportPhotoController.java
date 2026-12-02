package com.ecotrack.report.web;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.service.PhotoStorageService;
import com.ecotrack.report.service.ReportEventStream;
import com.ecotrack.report.service.ReportService;
import com.ecotrack.report.web.dto.ReportResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportPhotoController {

    private final ReportService reportService;
    private final ReportRepository reportRepository;
    private final PhotoStorageService photoStorage;
    private final ReportEventStream eventStream;

    public ReportPhotoController(
            ReportService reportService,
            ReportRepository reportRepository,
            PhotoStorageService photoStorage,
            ReportEventStream eventStream) {
        this.reportService = reportService;
        this.reportRepository = reportRepository;
        this.photoStorage = photoStorage;
        this.eventStream = eventStream;
    }

    @PostMapping(
            value = "/{id}/photo",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ReportResponse upload(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {

        Report report = reportService.findById(id);

        photoStorage.store(id, file);

        report.setPhotoUrl("/api/v1/reports/" + id + "/photo");

        Report saved = reportRepository.save(report);
        eventStream.publish(saved);

        return ReportResponse.fromEntity(saved);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> getPhoto(@PathVariable UUID id) {
        Report report = reportService.findById(id);

        if (report.getPhotoUrl() == null || report.getPhotoUrl().isBlank()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "This report has no photo"
            );
        }

        PhotoStorageService.StoredPhoto photo = photoStorage.load(id);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + id + "\""
                )
                .body(new FileSystemResource(photo.path()));
    }
}