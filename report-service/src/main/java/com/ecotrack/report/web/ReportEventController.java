package com.ecotrack.report.web;

import com.ecotrack.report.service.ReportEventStream;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class ReportEventController {

    private final ReportEventStream eventStream;

    public ReportEventController(ReportEventStream eventStream) {
        this.eventStream = eventStream;
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe() {
        return eventStream.subscribe();
    }
}