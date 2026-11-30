package com.ecotrack.report.service;

import com.ecotrack.contracts.collection.v1.CollectionInfo;
import com.ecotrack.contracts.collection.v1.PlanCollectionRequest;
import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.repo.ReportRepository;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class PlanningWorkflow {

    private static final String CIRCUIT_BREAKER_NAME = "collectionPlanning";

    private final ReportRepository reportRepository;
    private final CollectionClient collectionClient;
    private final Clock clock;
    private final CircuitBreaker circuitBreaker;
    private final ApplicationEventPublisher eventPublisher;
    private final ReportHistoryService historyService;
    private final ReportEventStream eventStream;

    public PlanningWorkflow(
            ReportRepository reportRepository,
            CollectionClient collectionClient,
            Clock clock,
            CircuitBreakerRegistry circuitBreakerRegistry,
            ApplicationEventPublisher eventPublisher) {
        this(reportRepository, collectionClient, clock, circuitBreakerRegistry,
                eventPublisher, null, null);
    }

    public PlanningWorkflow(
            ReportRepository reportRepository,
            CollectionClient collectionClient,
            Clock clock,
            CircuitBreakerRegistry circuitBreakerRegistry,
            ApplicationEventPublisher eventPublisher,
            ReportHistoryService historyService) {
        this(reportRepository, collectionClient, clock, circuitBreakerRegistry,
                eventPublisher, historyService, null);
    }

    @Autowired
    public PlanningWorkflow(
            ReportRepository reportRepository,
            CollectionClient collectionClient,
            Clock clock,
            CircuitBreakerRegistry circuitBreakerRegistry,
            ApplicationEventPublisher eventPublisher,
            ReportHistoryService historyService,
            ReportEventStream eventStream) {

        this.reportRepository = reportRepository;
        this.collectionClient = collectionClient;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
        this.historyService = historyService;
        this.eventStream = eventStream;

        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(5)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(2)
                .recordException(PlanningWorkflow::isTransientGrpcFailure)
                .build();

        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(
                CIRCUIT_BREAKER_NAME,
                config
        );
    }

    @Transactional
    public Report planCollection(
            UUID reportId,
            Instant scheduledFor,
            Priority priority) {

        if (reportId == null) {
            throw new IllegalArgumentException("reportId is required");
        }

        if (scheduledFor == null || !scheduledFor.isAfter(clock.instant())) {
            throw new IllegalArgumentException("scheduledFor must be a future date");
        }

        if (priority == null
                || priority == Priority.PRIORITY_UNSPECIFIED
                || priority == Priority.UNRECOGNIZED) {
            throw new IllegalArgumentException("A valid collection priority is required");
        }

        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Report not found: " + reportId
                ));

        ReportStatus previousStatus = report.getStatus();

        report.setStatus(ReportStatus.PENDING_PLANNING);
        reportRepository.save(report);

        recordStatusChange(
                report, previousStatus, ReportStatus.PENDING_PLANNING,
                "AGENT", "Collection planning requested"
        );

        PlanCollectionRequest request = PlanCollectionRequest.newBuilder()
                .setRequestId(reportId.toString())
                .setReportId(reportId.toString())
                .setAddress(report.getAddress() == null ? "" : report.getAddress())
                .setScheduledFor(toProtobufTimestamp(scheduledFor))
                .setPriority(priority)
                .build();

        try {
            CollectionInfo collection = circuitBreaker.executeSupplier(() -> {
                try {
                    return collectionClient.planCollection(request);
                } catch (StatusRuntimeException exception) {
                    if (isTransientGrpcFailure(exception)) {
                        throw new TransientGrpcException(exception);
                    }
                    throw exception;
                }
            });

            ReportStatus previous = report.getStatus();

            report.setCollectionId(collection.getId());
            report.setStatus(ReportStatus.PLANNED);
            report.setTransmissionError(null);

            Report saved = reportRepository.save(report);

            recordStatusChange(
                    saved, previous, ReportStatus.PLANNED,
                    "SYSTEM", "Collection successfully planned"
            );

            eventPublisher.publishEvent(new CollectionPlannedEvent(collection.getId()));

            if (eventStream != null) {
                eventStream.publish(saved);
            }

            return saved;

        } catch (TransientGrpcException | CallNotPermittedException exception) {
            return savePlanningFallback(report, exception);
        }
    }

    private Report savePlanningFallback(Report report, RuntimeException exception) {
        ReportStatus previous = report.getStatus();

        report.setStatus(ReportStatus.PENDING_PLANNING);
        report.setTransmissionError(
                "Collection planning temporarily unavailable: " + rootMessage(exception)
        );

        Report saved = reportRepository.save(report);

        recordStatusChange(
                saved, previous, ReportStatus.PENDING_PLANNING,
                "SYSTEM", "Collection planning temporarily unavailable"
        );

        if (eventStream != null) {
            eventStream.publish(saved);
        }

        return saved;
    }

    private void recordStatusChange(
            Report report,
            ReportStatus oldStatus,
            ReportStatus newStatus,
            String changedBy,
            String comment) {

        if (historyService != null && oldStatus != newStatus) {
            historyService.recordStatusChange(
                    report, oldStatus, newStatus, changedBy, comment
            );
        }
    }

    private static boolean isTransientGrpcFailure(Throwable throwable) {
        if (throwable instanceof TransientGrpcException) {
            return true;
        }

        if (!(throwable instanceof StatusRuntimeException)) {
            return false;
        }

        Status.Code code = ((StatusRuntimeException) throwable)
                .getStatus().getCode();

        return code == Status.Code.UNAVAILABLE
                || code == Status.Code.DEADLINE_EXCEEDED;
    }

    private static com.google.protobuf.Timestamp toProtobufTimestamp(Instant instant) {
        return com.google.protobuf.Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;

        while (current.getCause() != null) {
            current = current.getCause();
        }

        return current.getMessage() == null
                ? current.getClass().getSimpleName()
                : current.getMessage();
    }

    private static final class TransientGrpcException extends RuntimeException {
        private TransientGrpcException(Throwable cause) {
            super(cause);
        }
    }
}