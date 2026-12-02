package com.ecotrack.report.service;

import com.ecotrack.contracts.collection.v1.CollectionStatus;
import com.ecotrack.contracts.collection.v1.CollectionStatusEvent;
import com.ecotrack.contracts.collection.v1.WatchStatusRequest;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.repo.ReportRepository;
import com.google.protobuf.Timestamp;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CollectionStatusHandlerTest {

    private static final UUID REPORT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private static final String COLLECTION_ID =
            "33333333-3333-4333-8333-333333333333";

    private static final Instant NOW =
            Instant.parse("2026-11-28T12:00:00Z");

    @Mock
    private ReportRepository reportRepository;

    @Mock
    private ReportHistoryService historyService;

    private FakeRecordTransmitter recordTransmitter;
    private FakeCollectionClient collectionClient;
    private ManagedChannel channel;
    private CollectionStatusHandler handler;
    private Report report;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);

        channel = ManagedChannelBuilder
                .forAddress("localhost", 9090)
                .usePlaintext()
                .build();

        collectionClient = new FakeCollectionClient(channel);
        recordTransmitter = new FakeRecordTransmitter();

        handler = new CollectionStatusHandler(
                collectionClient,
                reportRepository,
                fixedClock,
                recordTransmitter,
                historyService
        );

        report = new Report(
                "Test reporter",
                "Waste collection test",
                WasteCategory.values()[0],
                35.7643,
                10.8113,
                "Monastir, Tunisia"
        );

        report.setCollectionId(COLLECTION_ID);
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

    private void prepareExistingReport() {
        when(reportRepository.findById(REPORT_ID))
                .thenReturn(Optional.of(report));

        lenient().when(reportRepository.save(any(Report.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CollectionStatusEvent event(CollectionStatus status) {
        return CollectionStatusEvent.newBuilder()
                .setCollectionId(COLLECTION_ID)
                .setReportId(REPORT_ID.toString())
                .setStatus(status)
                .build();
    }

    @Test
    void shouldUpdateReportToPlanned() {
        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_PLANNED)
        );

        assertEquals(ReportStatus.PLANNED, report.getStatus());
        verify(reportRepository).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.PLANNED,
                "SYSTEM",
                "Collection planned"
        );

        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldUpdateReportToInProgress() {
        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_IN_PROGRESS)
        );

        assertEquals(ReportStatus.IN_PROGRESS, report.getStatus());
        verify(reportRepository).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.IN_PROGRESS,
                "SYSTEM",
                "Collection started"
        );

        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldResolveReportAndTriggerMunicipalTransmission() {
        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_COMPLETED)
        );

        assertEquals(ReportStatus.RESOLVED, report.getStatus());
        assertEquals(NOW, report.getResolvedAt());

        verify(reportRepository).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.RESOLVED,
                "SYSTEM",
                "Collection completed"
        );

        assertEquals(1, recordTransmitter.transmitCalls);
        assertEquals(REPORT_ID, recordTransmitter.lastReportId);
    }

    @Test
    void shouldUseGrpcOccurredAtWhenProvided() {
        prepareExistingReport();

        Instant occurredAt = Instant.parse("2026-11-28T14:30:15Z");

        CollectionStatusEvent completedEvent =
                event(CollectionStatus.COLLECTION_STATUS_COMPLETED)
                        .toBuilder()
                        .setOccurredAt(Timestamp.newBuilder()
                                .setSeconds(occurredAt.getEpochSecond())
                                .setNanos(occurredAt.getNano())
                                .build())
                        .build();

        handler.handleEvent(COLLECTION_ID, completedEvent);

        assertEquals(ReportStatus.RESOLVED, report.getStatus());
        assertEquals(occurredAt, report.getResolvedAt());

        verify(reportRepository).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.RESOLVED,
                "SYSTEM",
                "Collection completed"
        );

        assertEquals(1, recordTransmitter.transmitCalls);
        assertEquals(REPORT_ID, recordTransmitter.lastReportId);
    }

    @Test
    void shouldRetryTransmissionWhenCompletedEventIsReceivedAgain() {
        report.setStatus(ReportStatus.RESOLVED);
        report.setResolvedAt(NOW);
        report.setTransmissionStatus(
                TransmissionStatus.PENDING_TRANSMISSION
        );

        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_COMPLETED)
        );

        assertEquals(ReportStatus.RESOLVED, report.getStatus());
        assertEquals(NOW, report.getResolvedAt());

        assertEquals(1, recordTransmitter.transmitCalls);
        assertEquals(REPORT_ID, recordTransmitter.lastReportId);

        verify(reportRepository, never()).save(any(Report.class));
        verifyNoInteractions(historyService);
    }

    @Test
    void shouldNotRetransmitAlreadyTransmittedReport() {
        report.setStatus(ReportStatus.RESOLVED);
        report.setResolvedAt(NOW);
        report.setTransmissionStatus(TransmissionStatus.TRANSMITTED);
        report.setTransmissionReference("MUN-2026-001");

        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_COMPLETED)
        );

        assertEquals(0, recordTransmitter.transmitCalls);

        verify(reportRepository, never()).save(any(Report.class));
        verifyNoInteractions(historyService);
    }

    @Test
    void shouldIgnoreEventFromAnotherCollection() {
        CollectionStatusEvent otherEvent = event(
                CollectionStatus.COLLECTION_STATUS_COMPLETED
        ).toBuilder()
                .setCollectionId("another-collection")
                .build();

        handler.handleEvent(COLLECTION_ID, otherEvent);

        verifyNoInteractions(reportRepository);
        verifyNoInteractions(historyService);
        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldNotRegressAlreadyResolvedReport() {
        report.setStatus(ReportStatus.RESOLVED);
        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_IN_PROGRESS)
        );

        assertEquals(ReportStatus.RESOLVED, report.getStatus());

        verify(reportRepository, never()).save(any(Report.class));
        verifyNoInteractions(historyService);
        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldIgnoreUnspecifiedStatus() {
        prepareExistingReport();

        handler.handleEvent(
                COLLECTION_ID,
                event(CollectionStatus.COLLECTION_STATUS_UNSPECIFIED)
        );

        assertEquals(ReportStatus.SUBMITTED, report.getStatus());

        verify(reportRepository, never()).save(any(Report.class));
        verifyNoInteractions(historyService);
        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldThrowWhenReportDoesNotExist() {
        when(reportRepository.findById(REPORT_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalStateException.class,
                () -> handler.handleEvent(
                        COLLECTION_ID,
                        event(CollectionStatus.COLLECTION_STATUS_COMPLETED)
                )
        );

        verify(reportRepository, never()).save(any(Report.class));
        verifyNoInteractions(historyService);
        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldThrowWhenGrpcReportIdIsInvalid() {
        CollectionStatusEvent invalidEvent = event(
                CollectionStatus.COLLECTION_STATUS_COMPLETED
        ).toBuilder()
                .setReportId("not-a-uuid")
                .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> handler.handleEvent(COLLECTION_ID, invalidEvent)
        );

        verifyNoInteractions(reportRepository);
        verifyNoInteractions(historyService);
        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldWatchCollectionStatusEvents() {
        prepareExistingReport();

        CollectionStatusEvent planned = event(
                CollectionStatus.COLLECTION_STATUS_PLANNED
        );

        CollectionStatusEvent inProgress = event(
                CollectionStatus.COLLECTION_STATUS_IN_PROGRESS
        );

        collectionClient.events = Arrays.asList(
                planned,
                inProgress
        );

        handler.watchCollection(COLLECTION_ID);

        assertNotNull(collectionClient.lastWatchRequest);
        assertEquals(
                COLLECTION_ID,
                collectionClient.lastWatchRequest.getCollectionId()
        );

        assertEquals(ReportStatus.IN_PROGRESS, report.getStatus());
        verify(reportRepository, times(2)).save(report);

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.SUBMITTED,
                ReportStatus.PLANNED,
                "SYSTEM",
                "Collection planned"
        );

        verify(historyService).recordStatusChange(
                report,
                ReportStatus.PLANNED,
                ReportStatus.IN_PROGRESS,
                "SYSTEM",
                "Collection started"
        );

        verify(historyService, times(2)).recordStatusChange(
                any(Report.class),
                any(),
                any(),
                anyString(),
                anyString()
        );

        assertEquals(0, recordTransmitter.transmitCalls);
    }

    @Test
    void shouldRejectBlankCollectionId() {
        assertThrows(
                IllegalArgumentException.class,
                () -> handler.watchCollection(" ")
        );

        assertEquals(0, collectionClient.watchCalls);
        assertEquals(0, recordTransmitter.transmitCalls);
        verifyNoInteractions(historyService);
    }

    private static class FakeRecordTransmitter extends RecordTransmitter {

        private int transmitCalls;
        private UUID lastReportId;

        FakeRecordTransmitter() {
            super(null, null, null, null);
        }

        @Override
        public Report transmit(UUID reportId) {
            transmitCalls++;
            lastReportId = reportId;
            return null;
        }
    }

    private static class FakeCollectionClient extends CollectionClient {

        private java.util.List<CollectionStatusEvent> events =
                Collections.emptyList();

        private WatchStatusRequest lastWatchRequest;
        private int watchCalls;

        FakeCollectionClient(ManagedChannel channel) {
            super(channel, 3000, 5000);
        }

        @Override
        public Iterator<CollectionStatusEvent> watchStatus(
                WatchStatusRequest request
        ) {
            watchCalls++;
            lastWatchRequest = request;
            return events.iterator();
        }
    }
}