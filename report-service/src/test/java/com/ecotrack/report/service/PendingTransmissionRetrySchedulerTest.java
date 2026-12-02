package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.repo.ReportRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PendingTransmissionRetrySchedulerTest {

    @Mock
    private ReportRepository reportRepository;

    @Mock
    private RecordTransmitter recordTransmitter;

    private PendingTransmissionRetryScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new PendingTransmissionRetryScheduler(
                reportRepository,
                recordTransmitter
        );
    }

    @Test
    void shouldRetryAllPendingTransmissions() {

        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        Report firstReport = mock(Report.class);
        Report secondReport = mock(Report.class);

        when(firstReport.getId()).thenReturn(firstId);
        when(secondReport.getId()).thenReturn(secondId);

        when(reportRepository.findPendingTransmission(
                ReportStatus.RESOLVED,
                TransmissionStatus.PENDING_TRANSMISSION
        )).thenReturn(List.of(firstReport, secondReport));

        scheduler.retryPendingTransmissions();

        verify(recordTransmitter).transmit(firstId);
        verify(recordTransmitter).transmit(secondId);
    }

    @Test
    void shouldDoNothingWhenThereAreNoPendingTransmissions() {

        when(reportRepository.findPendingTransmission(
                ReportStatus.RESOLVED,
                TransmissionStatus.PENDING_TRANSMISSION
        )).thenReturn(List.of());

        scheduler.retryPendingTransmissions();

        verifyNoInteractions(recordTransmitter);
    }

    @Test
    void shouldContinueWhenOneTransmissionRetryThrowsAnException() {

        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        Report firstReport = mock(Report.class);
        Report secondReport = mock(Report.class);

        when(firstReport.getId()).thenReturn(firstId);
        when(secondReport.getId()).thenReturn(secondId);

        when(reportRepository.findPendingTransmission(
                ReportStatus.RESOLVED,
                TransmissionStatus.PENDING_TRANSMISSION
        )).thenReturn(List.of(firstReport, secondReport));

        doThrow(new IllegalStateException("SOAP unavailable"))
                .when(recordTransmitter)
                .transmit(firstId);

        scheduler.retryPendingTransmissions();

        verify(recordTransmitter).transmit(firstId);
        verify(recordTransmitter).transmit(secondId);
    }
}