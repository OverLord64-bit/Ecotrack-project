package com.ecotrack.report.service;

import com.ecotrack.contracts.collection.v1.CollectionStatus;
import com.ecotrack.contracts.collection.v1.CollectionStatusEvent;
import com.ecotrack.contracts.collection.v1.WatchStatusRequest;
import com.ecotrack.report.collection.CollectionClient;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.repo.ReportRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Iterator;
import java.util.UUID;

@Service
public class CollectionStatusHandler {

    private final CollectionClient collectionClient;
    private final ReportRepository reportRepository;
    private final Clock clock;
    private final RecordTransmitter recordTransmitter;
    private final ReportStatusUpdater statusUpdater;

    // Constructeur conserve pour les tests existants.
    public CollectionStatusHandler(
            CollectionClient collectionClient,
            ReportRepository reportRepository,
            Clock clock,
            RecordTransmitter recordTransmitter) {

        this(
                collectionClient,
                reportRepository,
                clock,
                recordTransmitter,
                (ReportStatusUpdater) null
        );
    }

    // Constructeur conserve pour les tests avec historique.
    public CollectionStatusHandler(
            CollectionClient collectionClient,
            ReportRepository reportRepository,
            Clock clock,
            RecordTransmitter recordTransmitter,
            ReportHistoryService historyService) {

        this(
                collectionClient,
                reportRepository,
                clock,
                recordTransmitter,
                historyService == null
                        ? null
                        : new ReportStatusUpdater(
                                reportRepository,
                                historyService
                        )
        );
    }

    @Autowired
    public CollectionStatusHandler(
            CollectionClient collectionClient,
            ReportRepository reportRepository,
            Clock clock,
            RecordTransmitter recordTransmitter,
            ReportStatusUpdater statusUpdater) {

        this.collectionClient = collectionClient;
        this.reportRepository = reportRepository;
        this.clock = clock;
        this.recordTransmitter = recordTransmitter;
        this.statusUpdater = statusUpdater;
    }

    /**
     * Ecoute les evenements de statut d'une collecte via gRPC.
     */
    public void watchCollection(String collectionId) {

        if (collectionId == null || collectionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Collection ID must not be blank"
            );
        }

        WatchStatusRequest request = WatchStatusRequest.newBuilder()
                .setCollectionId(collectionId)
                .build();

        Iterator<CollectionStatusEvent> events =
                collectionClient.watchStatus(request);

        while (events.hasNext()) {
            handleEvent(collectionId, events.next());
        }
    }

    /**
     * Met a jour le rapport a partir d'un evenement gRPC.
     * Une collecte terminee declenche automatiquement la transmission SOAP.
     */
    void handleEvent(
            String expectedCollectionId,
            CollectionStatusEvent event) {

        if (!expectedCollectionId.equals(event.getCollectionId())) {
            return;
        }

        UUID reportId;

        try {
            reportId = UUID.fromString(event.getReportId());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "Invalid report ID received from collection service: "
                            + event.getReportId(),
                    exception
            );
        }

        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalStateException(
                        "Report not found: " + reportId
                ));

        if (!expectedCollectionId.equals(report.getCollectionId())) {
            return;
        }

        CollectionStatus status = event.getStatus();

        if (status == CollectionStatus.COLLECTION_STATUS_PLANNED) {

            if (report.getStatus() == ReportStatus.RESOLVED) {
                return;
            }

            updateStatus(
                    report,
                    ReportStatus.PLANNED,
                    "Collection planned"
            );

            return;
        }

        if (status == CollectionStatus.COLLECTION_STATUS_IN_PROGRESS) {

            if (report.getStatus() == ReportStatus.RESOLVED) {
                return;
            }

            updateStatus(
                    report,
                    ReportStatus.IN_PROGRESS,
                    "Collection started"
            );

            return;
        }

        if (status == CollectionStatus.COLLECTION_STATUS_COMPLETED) {

            if (report.getStatus() != ReportStatus.RESOLVED) {

                Instant resolvedAt = event.hasOccurredAt()
                        ? Instant.ofEpochSecond(
                                event.getOccurredAt().getSeconds(),
                                event.getOccurredAt().getNanos()
                        )
                        : clock.instant();

                report.setResolvedAt(resolvedAt);

                updateStatus(
                        report,
                        ReportStatus.RESOLVED,
                        "Collection completed"
                );
            }

            TransmissionStatus transmissionStatus =
                    report.getTransmissionStatus();

            if (transmissionStatus == null
                    || transmissionStatus ==
                    TransmissionStatus.PENDING_TRANSMISSION) {

                recordTransmitter.transmit(reportId);
            }

            return;
        }

        // Statut UNSPECIFIED ou non pris en charge.
    }

    private void updateStatus(
            Report report,
            ReportStatus newStatus,
            String comment) {

        if (statusUpdater != null) {
            statusUpdater.updateStatus(report, newStatus, comment);
            return;
        }

        // Compatibilite avec les anciens tests utilisant les constructeurs
        // sans service transactionnel.
        ReportStatus oldStatus = report.getStatus();

        if (oldStatus == newStatus) {
            return;
        }

        report.setStatus(newStatus);
        reportRepository.save(report);
    }
}