package com.ecotrack.report.web.citizen;

import com.ecotrack.report.auth.AuthenticatedUser;
import com.ecotrack.report.service.ReportEventStream;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Live progress of the signed-in citizen's own reports only. */
@RestController
@RequestMapping("/api/v1/citizen")
public class CitizenEventController {

    private final ReportEventStream eventStream;

    public CitizenEventController(ReportEventStream eventStream) {
        this.eventStream = eventStream;
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe(AuthenticatedUser citizen) {
        return eventStream.subscribeCitizen(citizen.accountId());
    }
}
