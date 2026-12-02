package com.ecotrack.report.service;

import com.ecotrack.contracts.municipal.SubmitCollectionRecordRequest;
import com.ecotrack.contracts.municipal.SubmitCollectionRecordResponse;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.soap.MunicipalClient;
import io.github.resilience4j.retry.Retry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.GregorianCalendar;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class RecordTransmitter {

    private final ReportRepository reportRepository;
    private final MunicipalClient municipalClient;
    private final Clock clock;
    private final Retry municipalTransmissionRetry;
    private final ReportEventStream eventStream;

    public RecordTransmitter(
            ReportRepository reportRepository,
            MunicipalClient municipalClient,
            Clock clock,
            Retry municipalTransmissionRetry) {
        this(reportRepository, municipalClient, clock, municipalTransmissionRetry, null);
    }

    @Autowired
    public RecordTransmitter(
            ReportRepository reportRepository,
            MunicipalClient municipalClient,
            Clock clock,
            Retry municipalTransmissionRetry,
            ReportEventStream eventStream) {

        this.reportRepository = reportRepository;
        this.municipalClient = municipalClient;
        this.clock = clock;
        this.municipalTransmissionRetry = municipalTransmissionRetry;
        this.eventStream = eventStream;
    }

    public Report transmit(UUID reportId) {
        if (reportId == null) {
            throw new IllegalArgumentException("Report ID must not be null");
        }

        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Report not found: " + reportId));

        if (report.getTransmissionStatus() == TransmissionStatus.TRANSMITTED) {
            return report;
        }

        if (report.getStatus() != ReportStatus.RESOLVED) {
            throw new IllegalStateException("Only resolved reports can be transmitted");
        }

        if (report.getCollectionId() == null || report.getCollectionId().isBlank()) {
            throw new IllegalStateException("Collection ID is required for municipal transmission");
        }

        Instant completedAt = report.getResolvedAt() != null
                ? report.getResolvedAt()
                : clock.instant();

        SubmitCollectionRecordRequest request = buildRequest(report, completedAt);

        report.setTransmissionStatus(TransmissionStatus.PENDING_TRANSMISSION);
        report.setTransmissionError(null);
        reportRepository.save(report);

        Supplier<SubmitCollectionRecordResponse> transmission =
                Retry.decorateSupplier(
                        municipalTransmissionRetry,
                        () -> {
                            int attempts = report.getTransmissionAttempts() == null
                                    ? 0 : report.getTransmissionAttempts();

                            report.setTransmissionAttempts(attempts + 1);
                            reportRepository.save(report);

                            return municipalClient.submitCollectionRecord(request);
                        }
                );

        try {
            SubmitCollectionRecordResponse response = transmission.get();

            if (!response.isAccepted()) {
                report.setTransmissionStatus(TransmissionStatus.REFUSED);
                report.setTransmissionError(
                        "Municipal service refused the collection record");
            } else {
                report.setTransmissionStatus(TransmissionStatus.TRANSMITTED);
                report.setTransmissionReference(response.getMunicipalReference());
                report.setTransmissionError(null);
            }

            Report saved = reportRepository.save(report);
            publish(saved);
            return saved;

        } catch (RuntimeException exception) {
            report.setTransmissionStatus(TransmissionStatus.PENDING_TRANSMISSION);
            report.setTransmissionError(getErrorMessage(exception));

            Report saved = reportRepository.save(report);
            publish(saved);
            return saved;
        }
    }

    private void publish(Report report) {
        if (eventStream != null) {
            eventStream.publish(report);
        }
    }

    private SubmitCollectionRecordRequest buildRequest(
            Report report,
            Instant completedAt) {

        SubmitCollectionRecordRequest request = new SubmitCollectionRecordRequest();

        request.setRecordId(report.getCollectionId());
        request.setReportId(report.getId().toString());
        request.setCollectionId(report.getCollectionId());

        try {
            GregorianCalendar calendar = GregorianCalendar.from(
                    completedAt.atZone(ZoneOffset.UTC));

            request.setCompletedAt(
                    DatatypeFactory.newInstance().newXMLGregorianCalendar(calendar));

        } catch (DatatypeConfigurationException exception) {
            throw new IllegalStateException(
                    "Unable to create SOAP completion date", exception);
        }

        request.setAddress(report.getAddress());
        request.setNotes(report.getDescription());

        return request;
    }

    private String getErrorMessage(Throwable exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}