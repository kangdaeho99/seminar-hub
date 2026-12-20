package com.seminarhub.monitoring.mobile;

import com.seminarhub.monitoring.protocol.ViewerSnapshot;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
final class ViewerFeed {

    private final Map<Long, Set<ViewerStream>> streams = new HashMap<>();
    private boolean accepting;
    // A missing snapshot means the upstream is unavailable. An empty snapshot means zero viewers.
    private Map<Long, Integer> counts;

    synchronized void open() {
        accepting = true;
    }

    synchronized ViewerStatus current(long seminarId) {
        return status(counts, seminarId);
    }

    private static ViewerStatus status(Map<Long, Integer> source, long seminarId) {
        return source == null ? new ViewerStatus(seminarId, false, null)
            : new ViewerStatus(seminarId, true, source.getOrDefault(seminarId, 0));
    }

    void receive(ViewerSnapshot snapshot) {
        Map<Long, Integer> next = new HashMap<>();
        for (var seminar : snapshot.getSeminarsList()) {
            next.put(seminar.getSeminarId(), seminar.getViewersCount());
        }
        replace(next);
    }

    void disconnected() {
        replace(null);
    }

    // Registration, initial delivery and later updates are ordered. Only writers perform HTTP I/O.
    private synchronized void replace(Map<Long, Integer> next) {
        var previous = counts;
        counts = next;
        streams.forEach((id, subscribers) -> {
            ViewerStatus latest = current(id);
            if (!latest.equals(status(previous, id))) {
                subscribers.forEach(stream -> stream.enqueue(latest));
            }
        });
    }

    synchronized SseEmitter subscribe(long seminarId) {
        if (!accepting) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        var stream = new ViewerStream(closed -> remove(seminarId, closed));
        streams.computeIfAbsent(seminarId, ignored -> new HashSet<>()).add(stream);
        return stream.start(current(seminarId));
    }

    private synchronized void remove(long seminarId, ViewerStream stream) {
        streams.computeIfPresent(seminarId, (id, subscriptions) -> {
            subscriptions.remove(stream);
            return subscriptions.isEmpty() ? null : subscriptions;
        });
    }

    synchronized void close() {
        accepting = false;
        counts = null;
        streams.values().forEach(subscribers -> subscribers.forEach(ViewerStream::close));
        streams.clear();
    }
}
