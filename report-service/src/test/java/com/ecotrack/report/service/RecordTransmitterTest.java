package com.ecotrack.report.service;

import com.ecotrack.contracts.municipal.SubmitCollectionRecordRequest;
import com.ecotrack.contracts.municipal.SubmitCollectionRecordResponse;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;
import com.ecotrack.report.domain.WasteCategory;
import com.ecotrack.report.repo.ReportRepository;
import com.ecotrack.report.soap.MunicipalClient;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.core.WebServiceTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecordTransmitterTest {

    private ReportRepository reportRepository;
    private FakeMunicipalClient municipalClient;
    private RecordTransmitter transmitter;
    private Report report;

    private final UUID reportId =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private static final String COLLECTION_ID =
            "33333333-3333-4333-8333-333333333333";

    private static final Instant COMPLETED_AT =
            Instant.parse("2026-11-28T10:00:00Z");

    @BeforeEach
    void setUp() {
        reportRepository = mock(ReportRepository.class);
        municipalClient = new FakeMunicipalClient();

        Clock clock = Clock.fixed(
                COMPLETED_AT,
                ZoneOffset.UTC
        );

        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(1))
                .retryOnException(
                        exception -> exception instanceof WebServiceIOException
                )
                .build();

        Retry retry = Retry.of("municipal-transmission-test", retryConfig);

        transmitter = new RecordTransmitter(
                reportRepository,
                municipalClient,
                clock,
                retry
        );

        report = new Report(
                "Test reporter",
                "Collection completed",
                WasteCategory.values()[0],
                35.7643,
                10.8113,
                "Monastir, Tunisia"
        );

        ReflectionTestUtils.setField(report, "id", reportId);

        report.setStatus(ReportStatus.RESOLVED);
        report.setCollectionId(COLLECTION_ID);
        report.setResolvedAt(COMPLETED_AT);

        when(reportRepository.findById(reportId))
                .thenReturn(Optional.of(report));

        when(reportRepository.save(any(Report.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void shouldTransmitSuccessfully() {
        municipalClient.addResponse(true, "MUN-2026-001");

        Report result = transmitter.transmit(reportId);

        assertThat(result.getTransmissionStatus())
                .isEqualTo(TransmissionStatus.TRANSMITTED);

        assertThat(result.getTransmissionReference())
                .isEqualTo("MUN-2026-001");

        assertThat(result.getTransmissionAttempts()).isEqualTo(1);
        assertThat(result.getTransmissionError()).isNull();

        assertThat(municipalClient.getCallCount()).isEqualTo(1);

        SubmitCollectionRecordRequest request =
                municipalClient.getLastRequest();

        assertThat(request.getRecordId()).isEqualTo(COLLECTION_ID);
        assertThat(request.getReportId()).isEqualTo(reportId.toString());
        assertThat(request.getCollectionId()).isEqualTo(COLLECTION_ID);
        assertThat(request.getAddress()).isEqualTo("Monastir, Tunisia");
        assertThat(request.getNotes()).isEqualTo("Collection completed");

        assertThat(request.getCompletedAt().toGregorianCalendar().toInstant())
                .isEqualTo(COMPLETED_AT);
    }

    @Test
    void shouldRetryAfterTemporaryErrors() {
        municipalClient.addFailure(
                new WebServiceIOException("Temporary SOAP error"));

        municipalClient.addFailure(
                new WebServiceIOException("Temporary SOAP error"));

        municipalClient.addResponse(true, "MUN-2026-002");

        Report result = transmitter.transmit(reportId);

        assertThat(result.getTransmissionStatus())
                .isEqualTo(TransmissionStatus.TRANSMITTED);

        assertThat(result.getTransmissionAttempts()).isEqualTo(3);
        assertThat(result.getTransmissionReference())
                .isEqualTo("MUN-2026-002");

        assertThat(municipalClient.getCallCount()).isEqualTo(3);
    }

    @Test
    void shouldKeepPendingAfterAllRetriesFail() {
        municipalClient.addFailure(
                new WebServiceIOException("SOAP unavailable"));

        municipalClient.addFailure(
                new WebServiceIOException("SOAP unavailable"));

        municipalClient.addFailure(
                new WebServiceIOException("SOAP unavailable"));

        Report result = transmitter.transmit(reportId);

        assertThat(result.getTransmissionStatus())
                .isEqualTo(TransmissionStatus.PENDING_TRANSMISSION);

        assertThat(result.getTransmissionAttempts()).isEqualTo(3);
        assertThat(result.getTransmissionError())
                .contains("SOAP unavailable");

        assertThat(municipalClient.getCallCount()).isEqualTo(3);
    }

    @Test
    void shouldMarkReportAsRefusedWhenMunicipalityRejectsIt() {
        municipalClient.addResponse(false, null);

        Report result = transmitter.transmit(reportId);

        assertThat(result.getTransmissionStatus())
                .isEqualTo(TransmissionStatus.REFUSED);

        assertThat(result.getTransmissionError())
                .contains("refused");

        assertThat(result.getTransmissionAttempts()).isEqualTo(1);
        assertThat(municipalClient.getCallCount()).isEqualTo(1);
    }

    @Test
    void shouldNotTransmitAlreadyTransmittedReport() {
        report.setTransmissionStatus(TransmissionStatus.TRANSMITTED);
        report.setTransmissionReference("MUN-ALREADY-001");
        report.setTransmissionAttempts(1);

        Report result = transmitter.transmit(reportId);

        assertThat(result.getTransmissionStatus())
                .isEqualTo(TransmissionStatus.TRANSMITTED);

        assertThat(result.getTransmissionReference())
                .isEqualTo("MUN-ALREADY-001");

        assertThat(municipalClient.getCallCount()).isZero();
    }

    @Test
    void shouldRejectReportThatIsNotResolved() {
        report.setStatus(ReportStatus.IN_PROGRESS);

        assertThatThrownBy(() -> transmitter.transmit(reportId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resolved");

        assertThat(municipalClient.getCallCount()).isZero();
    }

    @Test
    void shouldRejectReportWithoutCollectionId() {
        report.setCollectionId(null);

        assertThatThrownBy(() -> transmitter.transmit(reportId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Collection ID");

        assertThat(municipalClient.getCallCount()).isZero();
    }

    @Test
    void shouldRejectUnknownReport() {
        UUID unknownId = UUID.randomUUID();

        when(reportRepository.findById(unknownId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> transmitter.transmit(unknownId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Report not found");

        assertThat(municipalClient.getCallCount()).isZero();
    }

    private static class FakeMunicipalClient extends MunicipalClient {

        private final Deque<Object> outcomes = new ArrayDeque<>();

        private int callCount;
        private SubmitCollectionRecordRequest lastRequest;

        FakeMunicipalClient() {
            super((WebServiceTemplate) null);
        }

        void addResponse(boolean accepted, String reference) {
            SubmitCollectionRecordResponse response =
                    new SubmitCollectionRecordResponse();

            response.setAccepted(accepted);
            response.setMunicipalReference(reference);

            outcomes.add(response);
        }

        void addFailure(RuntimeException exception) {
            outcomes.add(exception);
        }

        @Override
        public SubmitCollectionRecordResponse submitCollectionRecord(
                SubmitCollectionRecordRequest request) {

            callCount++;
            lastRequest = request;

            Object outcome = outcomes.removeFirst();

            if (outcome instanceof RuntimeException) {
                throw (RuntimeException) outcome;
            }

            return (SubmitCollectionRecordResponse) outcome;
        }

        int getCallCount() {
            return callCount;
        }

        SubmitCollectionRecordRequest getLastRequest() {
            return lastRequest;
        }
    }
}