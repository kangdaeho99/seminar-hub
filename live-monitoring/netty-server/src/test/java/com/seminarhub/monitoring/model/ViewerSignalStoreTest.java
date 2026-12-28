package com.seminarhub.monitoring.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seminarhub.monitoring.protocol.ViewerSignal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ViewerSignalStoreTest {

    @Test
    void keepsTheLatestSignalPerSeminarAndMemberForTenSeconds() {
        ViewerSignalStore store = new ViewerSignalStore();
        Instant start = Instant.EPOCH;
        ViewerSignal first = ViewerSignal.newBuilder().setSeminarId(1).setMemberId(10).build();
        ViewerSignal otherSeminar = first.toBuilder().setSeminarId(2).build();
        ViewerSignal otherMember = first.toBuilder().setMemberId(20).build();

        store.recordViewerSignal(first, start);
        store.recordViewerSignal(otherSeminar, start.plusSeconds(1));
        store.recordViewerSignal(otherMember, start.plusSeconds(2));
        assertEquals(List.of(first, otherSeminar, otherMember),
            store.snapshotViewerSignals(start.plusSeconds(2)).getSignalsList());

        store.recordViewerSignal(first.toBuilder().build(), start.plusSeconds(3));
        assertEquals(List.of(otherSeminar, otherMember, first),
            store.snapshotViewerSignals(start.plusSeconds(10)).getSignalsList());
        assertEquals(List.of(first), store.snapshotViewerSignals(start.plusSeconds(12)).getSignalsList());
        assertEquals(0, store.snapshotViewerSignals(start.plusSeconds(13)).getSignalsCount());
    }
}
