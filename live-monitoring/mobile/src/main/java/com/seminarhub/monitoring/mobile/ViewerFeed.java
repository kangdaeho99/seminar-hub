package com.seminarhub.monitoring.mobile;

import com.seminarhub.monitoring.protocol.SeminarViewers;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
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

    private final Map<Long, Set<ViewerStream>> mapStreamsBySeminar = new HashMap<>();
    private boolean accepting;
    // A missing list means the upstream is unavailable. An empty list means zero viewers.
    private Map<Long, Integer> mapViewerCounts;

    synchronized void open() {
        accepting = true;
    }

    synchronized ViewerStatus current(long seminarId) {
        return status(mapViewerCounts, seminarId);
    }

    private static ViewerStatus status(Map<Long, Integer> mapSource, long seminarId) {
        return mapSource == null ? new ViewerStatus(seminarId, false, null)
            : new ViewerStatus(seminarId, true, mapSource.getOrDefault(seminarId, 0));
    }

    void receive(ViewerSignalList viewerSignalList) {
        Map<Long, Integer> mapNextCounts = new HashMap<>();
        for (SeminarViewers seminarViewers : viewerSignalList.getSeminarsList()) {
            mapNextCounts.put(seminarViewers.getSeminarId(), seminarViewers.getMemberIdsCount());
        }
        replace(mapNextCounts);
    }

    void disconnected() {
        replace(null);
    }

    // Registration, initial delivery and later updates are ordered. Only writers perform HTTP I/O.
    private synchronized void replace(Map<Long, Integer> mapNextCounts) {
        mapStreamsBySeminar.forEach((id, setSubscribers) -> {
            ViewerStatus viewerStatusLatest = status(mapNextCounts, id);
            if (!viewerStatusLatest.equals(current(id))) {
                setSubscribers.forEach(viewerStream -> viewerStream.enqueue(viewerStatusLatest));
            }
        });
        mapViewerCounts = mapNextCounts;
    }

    synchronized SseEmitter subscribe(long seminarId) {
        if (!accepting) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        ViewerStream viewerStream = new ViewerStream(viewerStreamClosed -> remove(seminarId, viewerStreamClosed));
        mapStreamsBySeminar.computeIfAbsent(seminarId, ignored -> new HashSet<>()).add(viewerStream);
        return viewerStream.start(current(seminarId));
    }

    private synchronized void remove(long seminarId, ViewerStream viewerStream) {
        mapStreamsBySeminar.computeIfPresent(seminarId, (id, setSubscriptions) -> {
            setSubscriptions.remove(viewerStream);
            return setSubscriptions.isEmpty() ? null : setSubscriptions;
        });
    }

    synchronized void close() {
        accepting = false;
        mapViewerCounts = null;
        mapStreamsBySeminar.values().forEach(setSubscribers -> setSubscribers.forEach(ViewerStream::close));
        mapStreamsBySeminar.clear();
    }
}
