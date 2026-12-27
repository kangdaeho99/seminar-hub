package com.seminarhub.monitoring.mobile.controller;

import com.seminarhub.monitoring.mobile.sse.ViewerSignalSseService;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequiredArgsConstructor
public class ViewerSignalController {

    private final ViewerSignalSseService viewerSignalSseService;

    @GetMapping(value = "/api/seminars/{seminarId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(
        @PathVariable("seminarId") long seminarId,
        @RequestHeader(name = "Last-Event-ID", defaultValue = "") String lastEventId) throws IOException {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noCache())
            .header("X-Accel-Buffering", "no")
            .body(viewerSignalSseService.subscribe(seminarId, lastEventId));
    }
}
