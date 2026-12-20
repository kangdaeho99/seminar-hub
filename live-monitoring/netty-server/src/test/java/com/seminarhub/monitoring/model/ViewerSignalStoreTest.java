package com.seminarhub.monitoring.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ViewerSignalStoreTest {

    private final ViewerSignalStore viewerSignalStore = new ViewerSignalStore();

    @Test
    void groupsDistinctMembersBySeminarInArrivalOrder() {
        Instant instantNow = Instant.now();
        viewerSignalStore.recordViewerSignal(signal(1, 7), instantNow);
        viewerSignalStore.recordViewerSignal(signal(2, 7), instantNow);
        viewerSignalStore.recordViewerSignal(signal(1, 8), instantNow);
        viewerSignalStore.recordViewerSignal(signal(1, 7), instantNow);

        ViewerSignalList viewerSignalList = viewerSignalStore.snapshotViewerSignals(instantNow);
        assertEquals(2, viewerSignalList.getSeminarsCount());
        assertEquals(1, viewerSignalList.getSeminars(0).getSeminarId());
        assertEquals(List.of(7L, 8L), viewerSignalList.getSeminars(0).getMemberIdsList());
        assertEquals(2, viewerSignalList.getSeminars(1).getSeminarId());
        assertEquals(List.of(7L), viewerSignalList.getSeminars(1).getMemberIdsList());
    }

    @Test
    void expiresViewersTenSecondsAfterTheirLastSignal() {
        Instant instantStart = Instant.parse("2026-01-01T00:00:00Z");
        viewerSignalStore.recordViewerSignal(signal(1, 7), instantStart);
        viewerSignalStore.recordViewerSignal(signal(1, 8), instantStart);
        viewerSignalStore.recordViewerSignal(signal(2, 7), instantStart);
        viewerSignalStore.recordViewerSignal(signal(1, 7), instantStart.plusSeconds(5));

        ViewerSignalList viewerSignalList = viewerSignalStore.snapshotViewerSignals(instantStart.plusSeconds(10));
        assertEquals(1, viewerSignalList.getSeminarsCount());
        assertEquals(1, viewerSignalList.getSeminars(0).getSeminarId());
        assertEquals(List.of(7L), viewerSignalList.getSeminars(0).getMemberIdsList());
        assertEquals(0, viewerSignalStore.snapshotViewerSignals(instantStart.plusSeconds(15)).getSeminarsCount());
    }

    private static ViewerSignal signal(long seminarId, long memberId) {
        return ViewerSignal.newBuilder().setSeminarId(seminarId).setMemberId(memberId).build();
    }
}
