package com.ecotrack.report.web.citizen;

import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.service.PhotoStorageService;
import com.ecotrack.report.service.ReportEventStream;
import com.ecotrack.report.service.ReportService;
import com.ecotrack.report.web.dto.CreateReportRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Citizen space: a citizen submits reports and follows only their own. Another citizen's report answers 404, exactly
 * like a report that does not exist.
 */
@RestController
@RequestMapping("/api/v1/citizen/reports")
public class CitizenReportController {

    private final ReportService reportService;
    private final ReportRepository reportRepository;
    private final PhotoStorageService photoStorage;
    private final ReportEventStream eventStream;
    private final CitizenProgressService progressService;

    public CitizenReportController(
            ReportService reportService,
            ReportRepository reportRepository,
            PhotoStorageService photoStorage,
            ReportEventStream eventStream,
            CitizenProgressService progressService) {
        this.reportService = reportService;
        this.reportRepository = reportRepository;
        this.photoStorage = photoStorage;
        this.eventStream = eventStream;
        this.progressService = progressService;
    }

    @GetMapping
    public CitizenReportPageResponse myReports(
            AuthenticatedUser citizen,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return CitizenReportPageResponse.fromPage(
                reportService.findByCitizen(citizen.accountId(), PageRequest.of(page, size))
                        .map(CitizenReportResponse::fromEntity));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CitizenReportResponse create(AuthenticatedUser citizen, @Valid @RequestBody CreateReportRequest request) {
        Report report = reportService.create(request, citizen.accountId(), citizen.displayName());
        return CitizenReportResponse.fromEntity(report);
    }

    @GetMapping("/{id}")
    public CitizenReportDetailResponse findById(AuthenticatedUser citizen, @PathVariable UUID id) {
        return progressService.detail(reportService.findOwnedBy(id, citizen.accountId()));
    }

    @PostMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CitizenReportResponse uploadPhoto(
            AuthenticatedUser citizen,
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {
        Report report = reportService.findOwnedBy(id, citizen.accountId());

        photoStorage.store(id, file);
        report.setPhotoUrl("/api/v1/citizen/reports/" + id + "/photo");

        Report saved = reportRepository.save(report);
        eventStream.publish(saved);
        return CitizenReportResponse.fromEntity(saved);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> getPhoto(AuthenticatedUser citizen, @PathVariable UUID id) {
        return photoStorage.download(reportService.findOwnedBy(id, citizen.accountId()));
    }
}
