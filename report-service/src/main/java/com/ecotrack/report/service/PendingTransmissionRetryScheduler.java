package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.repo.ReportRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PendingTransmissionRetryScheduler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(PendingTransmissionRetryScheduler.class);

    private final ReportRepository reportRepository;
    private final RecordTransmitter recordTransmitter;

    public PendingTransmissionRetryScheduler(
            ReportRepository reportRepository,
            RecordTransmitter recordTransmitter) {

        this.reportRepository = reportRepository;
        this.recordTransmitter = recordTransmitter;
    }

    @Scheduled(
            fixedDelayString =
                    "${ecotrack.transmission.retry.fixed-delay-ms:30000}"
    )
    public void retryPendingTransmissions() {

        List<Report> pendingReports =
                reportRepository.findPendingTransmission(
                        ReportStatus.RESOLVED,
                        TransmissionStatus.PENDING_TRANSMISSION
                );

        if (pendingReports.isEmpty()) {
            return;
        }

        LOGGER.info(
                "Found {} pending municipal transmissions",
                pendingReports.size()
        );

        for (Report report : pendingReports) {

            try {
                recordTransmitter.transmit(report.getId());

                LOGGER.info(
                        "Automatic transmission retry executed for report {}",
                        report.getId()
                );

            } catch (RuntimeException exception) {

                LOGGER.warn(
                        "Automatic transmission retry failed for report {}",
                        report.getId(),
                        exception
                );
            }
        }
    }
}