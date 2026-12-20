package com.seminarhub.monitoring.mobile;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/seminars/{seminarId}")
public class ViewerController {

    private final ViewerFeed viewerFeed;

    public ViewerController(ViewerFeed viewerFeed) {
        this.viewerFeed = viewerFeed;
    }

    @GetMapping(value = "/viewers", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ViewerStatus> viewers(@PathVariable("seminarId") long seminarId) {
        validate(seminarId);
        ViewerStatus viewerStatus = viewerFeed.current(seminarId);
        return ResponseEntity.status(viewerStatus.available() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
            .cacheControl(CacheControl.noStore()).body(viewerStatus);
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(@PathVariable("seminarId") long seminarId) {
        validate(seminarId);
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM)
            .cacheControl(CacheControl.noCache()).header("X-Accel-Buffering", "no")
            .body(viewerFeed.subscribe(seminarId));
    }

    private static void validate(long seminarId) {
        if (seminarId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "seminarId must be positive");
        }
    }
}
