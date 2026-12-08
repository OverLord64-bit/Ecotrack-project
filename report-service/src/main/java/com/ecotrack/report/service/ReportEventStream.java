package com.ecotrack.report.service;

import com.ecotrack.report.domain.CitizenStage;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live report changes over Server-Sent Events. Agents receive every change with its workflow details; a citizen only
 * receives changes of their own reports, reduced to the progress stage.
 */
@Component
public class ReportEventStream {

    private final ApplicationEventPublisher eventPublisher;

    private final CopyOnWriteArrayList<Subscriber> clients = new CopyOnWriteArrayList<>();

    public ReportEventStream(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    /** Every report change, with agent-only details. */
    public SseEmitter subscribeAgent() {
        return subscribe(null);
    }

    /** Only the changes of this citizen's reports, without any agent-side detail. */
    public SseEmitter subscribeCitizen(UUID citizenId) {
        if (citizenId == null) {
            throw new IllegalArgumentException("citizenId is required");
        }
        return subscribe(citizenId);
    }

    private SseEmitter subscribe(UUID citizenId) {
        SseEmitter emitter = new SseEmitter(0L);
        Subscriber subscriber = new Subscriber(emitter, citizenId);

        clients.add(subscriber);

        emitter.onCompletion(() -> clients.remove(subscriber));
        emitter.onTimeout(() -> clients.remove(subscriber));
        emitter.onError(error -> clients.remove(subscriber));

        try {
            // Force l'envoi des en-tetes HTTP des l'ouverture du flux.
            // Un commentaire SSE n'est pas un evenement metier.
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | RuntimeException exception) {
            clients.remove(subscriber);
            emitter.completeWithError(exception);
        }

        return emitter;
    }

    public void publish(Report report) {
        if (report == null) {
            return;
        }

        ReportEvent event = new ReportEvent(
                report.getId().toString(),
                report.getStatus(),
                report.getCollectionId(),
                report.getTransmissionStatus(),
                report.getTransmissionReference(),
                Instant.now()
        );

        CitizenReportEvent citizenEvent = new CitizenReportEvent(
                event.reportId(),
                CitizenStage.of(report.getStatus()),
                event.at()
        );

        eventPublisher.publishEvent(new ReportChanged(event, report.getCitizenId(), citizenEvent));
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onReportChanged(ReportChanged changed) {
        clients.removeIf(subscriber -> {
            Object payload;
            if (subscriber.isAgent()) {
                payload = changed.event();
            } else if (subscriber.citizenId().equals(changed.citizenId())) {
                payload = changed.citizenEvent();
            } else {
                return false;
            }
            try {
                subscriber.emitter().send(
                        SseEmitter.event()
                                .name("report")
                                .data(payload, MediaType.APPLICATION_JSON)
                );
                return false;
            } catch (IOException | RuntimeException exception) {
                // Le client a probablement ferme sa connexion.
                return true;
            }
        });
    }

    private record Subscriber(SseEmitter emitter, UUID citizenId) {
        boolean isAgent() {
            return citizenId == null;
        }
    }

    /** Agent view of a change. */
    public record ReportEvent(
            String reportId,
            ReportStatus status,
            String collectionId,
            TransmissionStatus transmissionStatus,
            String transmissionReference,
            Instant at
    ) {}

    /** Citizen view of a change: which report, and how far its collection has got. */
    public record CitizenReportEvent(String reportId, CitizenStage stage, Instant at) {}

    public record ReportChanged(ReportEvent event, UUID citizenId, CitizenReportEvent citizenEvent) {}
}
