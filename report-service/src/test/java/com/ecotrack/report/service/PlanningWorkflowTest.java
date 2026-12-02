package com.ecotrack.report.service;

import com.ecotrack.contracts.collection.v1.CollectionInfo;
import com.ecotrack.contracts.collection.v1.PlanCollectionRequest;
import com.ecotrack.contracts.collection.v1.Priority;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.repo.ReportRepository;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.context.ApplicationEventPublisher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlanningWorkflowTest {

    @Mock
    private ReportRepository reportRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private ReportHistoryService historyService;

    private FakeCollectionClient collectionClient;
    private ManagedChannel channel;
    private PlanningWorkflow planningWorkflow;

    private final UUID reportId =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private final Instant now =
            Instant.parse("2026-11-28T12:00:00Z");

    private Report report;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        channel = ManagedChannelBuilder
                .forAddress("localhost", 9090)
                .usePlaintext()
                .build();

        collectionClient = new FakeCollectionClient(channel);

        planningWorkflow = new PlanningWorkflow(
                reportRepository,
                collectionClient,
                fixedClock,
                CircuitBreakerRegistry.ofDefaults(),
                eventPublisher,
                historyService
        );

        report = new Report(
                "Test reporter",
                "Waste collection test",
                com.ecotrack.report.domain.WasteCategory.values()[0],
                35.7643,
                10.8113,
                "Monastir, Tunisia"
        );

        lenient().when(reportRepository.findById(reportId))
                .thenReturn(Optional.of(report));

        lenient().when(reportRepository.save(any(Report.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (channel != null) {
            channel.shutdownNow();
            channel.awaitTermination(
                    5,
                    java.util.concurrent.TimeUnit.SECONDS
            );
        }
    }

    @Test
    void shouldPlanCollectionSuccessfully() {
        String collectionId =
                "33333333-3333-4333-8333-333333333333";

        collectionClient.response = CollectionInfo.newBuilder()
                .setId(collectionId)
                .setReportId(reportId.toString())
                .setStatus(
                        com.ecotrack.contracts.collection.v1.CollectionStatus
                                .COLLECTION_STATUS_PLANNED
                )
                .build();

        Report result = planningWorkflow.planCollection(
                reportId,
                now.plusSeconds(300),
                Priority.PRIORITY_NORMAL
        );

        assertSame(report, result);
        assertEquals(ReportStatus.PLANNED, result.getStatus());
        assertEquals(collectionId, result.getCollectionId());
        assertNull(result.getTransmissionError());

        assertEquals(1, collectionClient.calls);

        PlanCollectionRequest sentRequest = collectionClient.lastRequest;

        assertNotNull(sentRequest);
        assertEquals(reportId.toString(), sentRequest.getRequestId());
        assertEquals(reportId.toString(), sentRequest.getReportId());
        assertEquals("Monastir, Tunisia", sentRequest.getAddress());
        assertEquals(Priority.PRIORITY_NORMAL, sentRequest.getPriority());
        assertEquals(
                now.plusSeconds(300).getEpochSecond(),
                sentRequest.getScheduledFor().getSeconds()
        );

        verify(reportRepository, times(2)).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.PENDING_PLANNING,
                "AGENT",
                "Collection planning requested"
        );

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.PENDING_PLANNING,
                ReportStatus.PLANNED,
                "SYSTEM",
                "Collection successfully planned"
        );

        verify(historyService, times(2)).recordStatusChange(
                any(Report.class),
                any(),
                any(),
                anyString(),
                anyString()
        );

        ArgumentCaptor<CollectionPlannedEvent> eventCaptor =
                ArgumentCaptor.forClass(CollectionPlannedEvent.class);

        verify(eventPublisher).publishEvent(eventCaptor.capture());

        assertEquals(
                collectionId,
                eventCaptor.getValue().collectionId()
        );
    }

    @Test
    void shouldKeepReportPendingWhenGrpcIsUnavailable() {
        collectionClient.failure = Status.UNAVAILABLE
                .withDescription("Collection Service unavailable")
                .asRuntimeException();

        Report result = planningWorkflow.planCollection(
                reportId,
                now.plusSeconds(300),
                Priority.PRIORITY_NORMAL
        );

        assertSame(report, result);
        assertEquals(ReportStatus.PENDING_PLANNING, result.getStatus());
        assertNotNull(result.getTransmissionError());
        assertTrue(result.getTransmissionError().contains(
                "Collection planning temporarily unavailable"
        ));

        assertEquals(1, collectionClient.calls);
        verify(reportRepository, times(2)).save(report);
        verifyNoInteractions(eventPublisher);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.PENDING_PLANNING,
                "AGENT",
                "Collection planning requested"
        );

        verify(historyService, times(1)).recordStatusChange(
                any(Report.class),
                any(),
                any(),
                anyString(),
                anyString()
        );
    }

    @Test
    void shouldPropagateBusinessGrpcErrors() {
        collectionClient.failure = Status.INVALID_ARGUMENT
                .withDescription("Invalid collection request")
                .asRuntimeException();

        assertThrows(
                StatusRuntimeException.class,
                () -> planningWorkflow.planCollection(
                        reportId,
                        now.plusSeconds(300),
                        Priority.PRIORITY_NORMAL
                )
        );

        assertEquals(
                ReportStatus.PENDING_PLANNING,
                report.getStatus()
        );

        assertEquals(1, collectionClient.calls);

        verify(reportRepository).save(report);
        verifyNoInteractions(eventPublisher);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.PENDING_PLANNING,
                "AGENT",
                "Collection planning requested"
        );

        verify(historyService, times(1)).recordStatusChange(
                any(Report.class),
                any(),
                any(),
                anyString(),
                anyString()
        );
    }

    @Test
    void shouldRejectPastScheduledDate() {
        assertThrows(
                IllegalArgumentException.class,
                () -> planningWorkflow.planCollection(
                        reportId,
                        now.minusSeconds(60),
                        Priority.PRIORITY_NORMAL
                )
        );

        verifyNoInteractions(reportRepository);
        verifyNoInteractions(eventPublisher);
        verifyNoInteractions(historyService);

        assertEquals(0, collectionClient.calls);
    }

    /**
     * Faux client gRPC : permet de tester le workflow sans serveur reel
     * et sans simuler la classe concrete avec Mockito.
     */
    private static class FakeCollectionClient extends CollectionClient {

        private CollectionInfo response;
        private RuntimeException failure;
        private PlanCollectionRequest lastRequest;
        private int calls;

        FakeCollectionClient(ManagedChannel channel) {
            super(channel, 3000, 5000);
        }

        @Override
        public CollectionInfo planCollection(PlanCollectionRequest request) {
            calls++;
            lastRequest = request;

            if (failure != null) {
                throw failure;
            }

            return response;
        }
    }
}