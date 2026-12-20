package com.seminarhub.monitoring.model;

import com.seminarhub.monitoring.dto.ActiveViewers;
import com.seminarhub.monitoring.dto.ActiveViewers.Seminar;
import com.seminarhub.monitoring.dto.ActiveViewers.Viewer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ViewerRegistry {

    private record ViewerKey(long seminarId, long memberId) {}

    private final ConcurrentHashMap<ViewerKey, Instant> lastSeen = new ConcurrentHashMap<>();

    public void report(long seminarId, long memberId, Instant receivedAt) {
        lastSeen.merge(new ViewerKey(seminarId, memberId), receivedAt,
                (previous, incoming) -> incoming.isAfter(previous) ? incoming : previous);
    }

    public void expire(Instant now) {
        Instant cutoff = now.minusSeconds(30);
        lastSeen.forEach((key, receivedAt) -> {
            if (!receivedAt.isAfter(cutoff)) {
                lastSeen.remove(key, receivedAt);
            }
        });
    }

    public ActiveViewers snapshot() {
        Map<Long, List<Viewer>> bySeminar = new HashMap<>();
        lastSeen.forEach((key, receivedAt) -> bySeminar
                .computeIfAbsent(key.seminarId(), ignored -> new ArrayList<>())
                .add(new Viewer(key.memberId(), receivedAt)));
        return new ActiveViewers(bySeminar.entrySet().stream()
                .map(entry -> new Seminar(entry.getKey(), List.copyOf(entry.getValue())))
                .toList());
    }
}
