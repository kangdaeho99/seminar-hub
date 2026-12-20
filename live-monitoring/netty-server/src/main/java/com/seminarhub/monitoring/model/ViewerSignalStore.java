package com.seminarhub.monitoring.model;

import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ViewerSignalStore {

    private final Map<Long, Map<Long, Instant>> mapViewersBySeminar = new LinkedHashMap<>();

    public void recordViewerSignal(ViewerSignal viewerSignal, Instant instantReceivedAt) {
        mapViewersBySeminar.computeIfAbsent(viewerSignal.getSeminarId(), ignored -> new LinkedHashMap<>())
            .put(viewerSignal.getMemberId(), instantReceivedAt);
    }

    public ViewerSignalList snapshotViewerSignals(Instant instantNow) {
        Instant instantCutoff = instantNow.minusSeconds(10);
        mapViewersBySeminar.values().removeIf(mapViewers -> {
            mapViewers.values().removeIf(instantReceivedAt -> !instantReceivedAt.isAfter(instantCutoff));
            return mapViewers.isEmpty();
        });

        ViewerSignalList.Builder viewerSignalListBuilder = ViewerSignalList.newBuilder();
        mapViewersBySeminar.forEach((seminarId, mapViewers) -> viewerSignalListBuilder.addSeminarsBuilder()
            .setSeminarId(seminarId).addAllMemberIds(mapViewers.keySet()));
        return viewerSignalListBuilder.build();
    }
}
