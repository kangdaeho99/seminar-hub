package com.seminarhub.monitoring.mobile.sse;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
@Slf4j
public final class ViewerSignalSseService {

    private final Map<Long, List<SseEmitter>> subscriptions = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long memberId) throws IOException {
        SseEmitter emitter = new SseEmitter(Duration.ofMinutes(30).toMillis());
        emitter.send(SseEmitter.event().name("connected").data(""));

        synchronized (subscriptions) {
            List<SseEmitter> subscribers = new ArrayList<>(subscriptions.getOrDefault(memberId, List.of()));
            subscribers.add(emitter);
            subscriptions.put(memberId, subscribers);
        }

        emitter.onCompletion(new Runnable() {
            @Override
            public void run() {
                synchronized (subscriptions) {
                    List<SseEmitter> subscribers = new ArrayList<>(subscriptions.get(memberId));
                    subscribers.remove(emitter);
                    if (subscribers.isEmpty()) {
                        subscriptions.remove(memberId);
                    } else {
                        subscriptions.put(memberId, subscribers);
                    }
                }
            }
        });
        return emitter;
    }

    public void send(long seminarId, long memberId) {
        for (SseEmitter emitter : subscriptions.getOrDefault(memberId, List.of())) {
            try {
                emitter.send(seminarId);
            } catch (IOException | IllegalStateException e) {
                log.debug("SSE send failed for member {} ({})", memberId, e.getMessage());
            }
        }
    }
}
