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

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Orchestre la planification d'une collecte auprÃ¨s du Collection Service.
 *
 * Les erreurs gRPC transitoires sont prises en charge par le Circuit Breaker.
 * Les erreurs mÃ©tier gRPC sont propagÃ©es et ne sont pas comptabilisÃ©es
 * comme des dÃ©faillances du Circuit Breaker.
 */
@Service
public class PlanningWorkflow {

    private static final String CIRCUIT_BREAKER_NAME = "collectionPlanning";

    private final ReportRepository reportRepository;
    private final CollectionClient collectionClient;
    private final Clock clock;
    private final CircuitBreaker circuitBreaker;
    private final ApplicationEventPublisher eventPublisher;

    public PlanningWorkflow(
            ReportRepository reportRepository,
            CollectionClient collectionClient,
            Clock clock,
            CircuitBreakerRegistry circuitBreakerRegistry,
            ApplicationEventPublisher eventPublisher) {

        this.reportRepository = reportRepository;
        this.collectionClient = collectionClient;
        this.clock = clock;
        this.eventPublisher = eventPublisher;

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

    /**
     * Planifie une collecte pour un signalement existant.
     *
     * @param reportId identifiant du signalement
     * @param scheduledFor date future souhaitÃ©e
     * @param priority prioritÃ© de la collecte
     * @return signalement mis Ã  jour
     */
    @Transactional
    public Report planCollection(
            UUID reportId,
            Instant scheduledFor,
            Priority priority) {

        if (reportId == null) {
            throw new IllegalArgumentException("reportId is required");
        }

        if (scheduledFor == null || !scheduledFor.isAfter(clock.instant())) {
            throw new IllegalArgumentException(
                    "scheduledFor must be a future date"
            );
        }

        if (priority == null || priority == Priority.PRIORITY_UNSPECIFIED
                || priority == Priority.UNRECOGNIZED) {
            throw new IllegalArgumentException(
                    "A valid collection priority is required"
            );
        }

        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Report not found: " + reportId
                ));

        report.setStatus(ReportStatus.PENDING_PLANNING);
        reportRepository.save(report);

        PlanCollectionRequest request = PlanCollectionRequest.newBuilder()
                // Stable idempotency key: retrying this report uses the same request ID.
                .setRequestId(reportId.toString())
                .setReportId(reportId.toString())
                .setAddress(report.getAddress() == null ? "" : report.getAddress())
                .setScheduledFor(toProtobufTimestamp(scheduledFor))
                .setPriority(priority)
                .build();

        AtomicReference<CollectionInfo> result = new AtomicReference<>();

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

            result.set(collection);

            report.setCollectionId(collection.getId());
            report.setStatus(ReportStatus.PLANNED);
            report.setTransmissionError(null);

            Report savedReport = reportRepository.save(report);

            // Le listener démarrera le suivi uniquement après le commit.
            eventPublisher.publishEvent(
                    new CollectionPlannedEvent(collection.getId())
            );

            return savedReport;

        } catch (TransientGrpcException | CallNotPermittedException exception) {
            return savePlanningFallback(report, exception);
        }
    }

    private Report savePlanningFallback(Report report, RuntimeException exception) {
        report.setStatus(ReportStatus.PENDING_PLANNING);
        report.setTransmissionError(
                "Collection planning temporarily unavailable: "
                        + rootMessage(exception)
        );

        return reportRepository.save(report);
    }

    private static boolean isTransientGrpcFailure(Throwable throwable) {
        if (throwable instanceof TransientGrpcException) {
            return true;
        }

        if (!(throwable instanceof StatusRuntimeException)) {
            return false;
        }

        Status.Code code = ((StatusRuntimeException) throwable)
                .getStatus()
                .getCode();

        return code == Status.Code.UNAVAILABLE
                || code == Status.Code.DEADLINE_EXCEEDED;
    }

    private static com.google.protobuf.Timestamp toProtobufTimestamp(
            Instant instant) {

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

        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message;
    }

    /**
     * Exception interne utilisÃ©e pour signaler uniquement les erreurs
     * de transport gRPC que le Circuit Breaker doit comptabiliser.
     */
    private static final class TransientGrpcException
            extends RuntimeException {

        private TransientGrpcException(Throwable cause) {
            super(cause);
        }
    }
}