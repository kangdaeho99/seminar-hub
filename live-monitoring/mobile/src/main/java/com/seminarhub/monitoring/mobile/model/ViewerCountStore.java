package com.seminarhub.monitoring.mobile.model;

import com.seminarhub.monitoring.protocol.SeminarViewers;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public final class ViewerCountStore {

    private volatile Map<Long, Integer> viewerCounts = Map.of();

    public void replaceViewerCounts(ViewerSignalList signals) {
        Map<Long, Integer> counts = new HashMap<>();
        for (SeminarViewers seminar : signals.getSeminarsList()) {
            counts.put(seminar.getSeminarId(), seminar.getMemberIdsCount());
        }
        viewerCounts = counts;
    }

    public int viewerCount(long seminarId) {
        return viewerCounts.getOrDefault(seminarId, 0);
    }
}
