package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class ReportEventStream {

    private final ApplicationEventPublisher eventPublisher;

    private final CopyOnWriteArrayList<SseEmitter> clients =
            new CopyOnWriteArrayList<>();

    public ReportEventStream(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);

        clients.add(emitter);

        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> clients.remove(emitter));
        emitter.onError(error -> clients.remove(emitter));

        try {
            // Force l'envoi des en-tetes HTTP des l'ouverture du flux.
            // Un commentaire SSE n'est pas un evenement metier.
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | RuntimeException exception) {
            clients.remove(emitter);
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

        eventPublisher.publishEvent(new ReportChanged(event));
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onReportChanged(ReportChanged changed) {
        clients.removeIf(emitter -> {
            try {
                emitter.send(
                        SseEmitter.event()
                                .name("report")
                                .data(changed.event(), MediaType.APPLICATION_JSON)
                );
                return false;
            } catch (IOException | RuntimeException exception) {
                // Le client a probablement ferme sa connexion.
                return true;
            }
        });
    }

    public record ReportEvent(
            String reportId,
            com.ecotrack.report.domain.ReportStatus status,
            String collectionId,
            com.ecotrack.report.domain.TransmissionStatus transmissionStatus,
            String transmissionReference,
            Instant at
    ) {}

    public record ReportChanged(ReportEvent event) {}
}