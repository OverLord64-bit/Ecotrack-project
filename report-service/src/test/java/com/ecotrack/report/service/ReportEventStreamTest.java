package com.ecotrack.report.service;

import com.ecotrack.report.domain.CitizenStage;
import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.WasteCategory;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportEventStreamTest {

    @Test
    void citizenEventCarriesOnlyTheStageAndTheOwner() {
        AtomicReference<Object> published = new AtomicReference<>();
        ApplicationEventPublisher publisher = published::set;
        ReportEventStream stream = new ReportEventStream(publisher);

        UUID owner = UUID.randomUUID();
        Report report = new Report("Amina", "tyres", WasteCategory.BULKY, 36.8, 10.18, null);
        ReflectionTestUtils.setField(report, "id", UUID.randomUUID());
        report.setCitizenId(owner);
        report.setStatus(ReportStatus.PENDING_PLANNING);

        stream.publish(report);

        ReportEventStream.ReportChanged changed = (ReportEventStream.ReportChanged) published.get();
        assertEquals(owner, changed.citizenId());
        assertEquals(CitizenStage.RECEIVED, changed.citizenEvent().stage());
        assertEquals(ReportStatus.PENDING_PLANNING, changed.event().status());
    }

    @Test
    void internalStatesAreFoldedIntoCitizenStages() {
        assertEquals(CitizenStage.RECEIVED, CitizenStage.of(ReportStatus.SUBMITTED));
        assertEquals(CitizenStage.RECEIVED, CitizenStage.of(ReportStatus.PENDING_PLANNING));
        assertEquals(CitizenStage.SCHEDULED, CitizenStage.of(ReportStatus.PLANNED));
        assertEquals(CitizenStage.IN_PROGRESS, CitizenStage.of(ReportStatus.IN_PROGRESS));
        assertEquals(CitizenStage.COLLECTED, CitizenStage.of(ReportStatus.RESOLVED));
        assertEquals(CitizenStage.CLOSED, CitizenStage.of(ReportStatus.REJECTED));
    }
}
