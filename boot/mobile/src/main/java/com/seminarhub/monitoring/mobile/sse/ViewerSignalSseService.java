package com.seminarhub.monitoring.mobile.sse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
@Slf4j
public final class ViewerSignalSseService {

    private final Map<Long, List<SseEmitter>> subscriptions = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long memberId) throws IOException {
        SseEmitter emitter = new SseEmitter(0L); // 비동기 요청 타임아웃 비활성화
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

    @Scheduled(fixedRate = 30_000)
    public void sendHeartbeat() {
        for (Map.Entry<Long, List<SseEmitter>> entry : subscriptions.entrySet()) {
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException e) {
                    log.debug("SSE heartbeat failed for member {} ({})", entry.getKey(), e.getMessage());
                }
            }
        }
    }
}
