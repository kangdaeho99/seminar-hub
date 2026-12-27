package com.seminarhub.monitoring.mobile.sse;

import com.seminarhub.monitoring.protocol.SeminarViewers;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public final class ViewerSignalSseService {

    private final Map<Long, List<SseEmitter>> subscribersBySeminarId = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long seminarId, String lastEventId) throws IOException {
        SseEmitter emitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("seminarId", seminarId);
        if (!lastEventId.isEmpty()) {
            data.put("lastEventId", lastEventId);
        }
        emitter.send(SseEmitter.event()
            .id(UUID.randomUUID().toString())
            .name("connected")
            .data(data, MediaType.APPLICATION_JSON));
        emitter.onCompletion(() -> unsubscribe(seminarId, emitter));
        subscribersBySeminarId.compute(seminarId, (id, subscribers) -> {
            if (subscribers == null) {
                subscribers = new CopyOnWriteArrayList<>();
            }
            subscribers.add(emitter);
            return subscribers;
        });
        return emitter;
    }

    public boolean hasSubscribers(long seminarId) {
        return subscribersBySeminarId.containsKey(seminarId);
    }

    public void send(SeminarViewers seminar) {
        long seminarId = seminar.getSeminarId();
        Map<String, Object> data = Map.of("seminarId", seminarId, "viewerCount", seminar.getMemberIdsCount());
        for (SseEmitter emitter : subscribersBySeminarId.getOrDefault(seminarId, List.of())) {
            try {
                emitter.send(data, MediaType.APPLICATION_JSON);
            } catch (IOException | IllegalStateException disconnected) {
                unsubscribe(seminarId, emitter);
            }
        }
    }

    private void unsubscribe(long seminarId, SseEmitter emitter) {
        subscribersBySeminarId.computeIfPresent(seminarId, (id, subscribers) -> {
            subscribers.remove(emitter);
            return subscribers.isEmpty() ? null : subscribers;
        });
    }
}
