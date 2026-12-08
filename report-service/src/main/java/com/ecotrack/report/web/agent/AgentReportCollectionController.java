package com.ecotrack.report.web.agent;

import com.ecotrack.contracts.collection.v1.CollectionInfo;
import com.ecotrack.contracts.collection.v1.GetCollectionRequest;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.service.ReportService;
import com.ecotrack.report.web.dto.CollectionInfoResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agent/reports")
public class AgentReportCollectionController {

    private final ReportService reportService;
    private final CollectionClient collectionClient;

    public AgentReportCollectionController(
            ReportService reportService,
            CollectionClient collectionClient) {
        this.reportService = reportService;
        this.collectionClient = collectionClient;
    }

    @GetMapping("/{id}/collection")
    public CollectionInfoResponse getCollection(@PathVariable UUID id) {
        Report report = reportService.findById(id);

        if (report.getCollectionId() == null
                || report.getCollectionId().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No collection is associated with this report"
            );
        }

        GetCollectionRequest request = GetCollectionRequest.newBuilder()
                .setCollectionId(report.getCollectionId())
                .build();

        try {
            CollectionInfo collection = collectionClient.getCollection(request);
            return CollectionInfoResponse.fromProto(collection);
        } catch (StatusRuntimeException exception) {
            if (exception.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Collection not found"
                );
            }

            if (exception.getStatus().getCode() == Status.Code.UNAVAILABLE
                    || exception.getStatus().getCode() == Status.Code.DEADLINE_EXCEEDED) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Collection service is temporarily unavailable"
                );
            }

            throw exception;
        }
    }
}