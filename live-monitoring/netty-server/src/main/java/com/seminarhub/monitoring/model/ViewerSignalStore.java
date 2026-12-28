package com.seminarhub.monitoring.model;

import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;

public final class ViewerSignalStore {

    private final LinkedHashMap<ViewerSignal, Instant> signals = new LinkedHashMap<>();

    public void recordViewerSignal(ViewerSignal signal, Instant receivedAt) {
        signals.putLast(signal, receivedAt);
    }

    public ViewerSignalList snapshotViewerSignals(Instant now) {
        Instant cutoff = now.minusSeconds(10);
        Iterator<Instant> timestamps = signals.values().iterator();
        while (timestamps.hasNext() && !timestamps.next().isAfter(cutoff)) {
            timestamps.remove();
        }
        return ViewerSignalList.newBuilder().addAllSignals(signals.keySet()).build();
    }
}
