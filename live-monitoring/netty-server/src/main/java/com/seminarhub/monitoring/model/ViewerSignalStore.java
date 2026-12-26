package com.seminarhub.monitoring.model;

import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ViewerSignalStore {

    private final Map<Long, LinkedHashMap<Long, Instant>> mapViewersBySeminar = new LinkedHashMap<>();

    public void recordViewerSignal(ViewerSignal viewerSignal, Instant instantReceivedAt) {
        long seminarId = viewerSignal.getSeminarId();
        LinkedHashMap<Long, Instant> viewers = mapViewersBySeminar.computeIfAbsent(
            seminarId, ignored -> new LinkedHashMap<>());
        viewers.putLast(viewerSignal.getMemberId(), instantReceivedAt);
    }

    public ViewerSignalList snapshotViewerSignals(Instant instantNow) {
        Instant instantCutoff = instantNow.minusSeconds(10);
        ViewerSignalList.Builder viewerSignalListBuilder = ViewerSignalList.newBuilder();
        Iterator<Map.Entry<Long, LinkedHashMap<Long, Instant>>> seminars = mapViewersBySeminar.entrySet().iterator();
        while (seminars.hasNext()) {
            Map.Entry<Long, LinkedHashMap<Long, Instant>> seminar = seminars.next();
            LinkedHashMap<Long, Instant> viewers = seminar.getValue();

            Iterator<Instant> timestamps = viewers.values().iterator();
            while (timestamps.hasNext()) {
                Instant lastSignal = timestamps.next();
                if (lastSignal.isAfter(instantCutoff)) {
                    break;
                }
                timestamps.remove();
            }

            if (viewers.isEmpty()) {
                seminars.remove();
                continue;
            }

            viewerSignalListBuilder.addSeminarsBuilder()
                .setSeminarId(seminar.getKey())
                .addAllMemberIds(viewers.keySet());
        }
        return viewerSignalListBuilder.build();
    }
}
