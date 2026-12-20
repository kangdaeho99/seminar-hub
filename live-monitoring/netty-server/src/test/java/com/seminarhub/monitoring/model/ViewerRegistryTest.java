package com.seminarhub.monitoring.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seminarhub.monitoring.dto.ActiveViewers;
import com.seminarhub.monitoring.dto.ActiveViewers.Seminar;
import com.seminarhub.monitoring.dto.ActiveViewers.Viewer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ViewerRegistryTest {

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    private final ViewerRegistry registry = new ViewerRegistry();

    @Test
    void groupsViewersBySeminarEvenWhenOneMemberAttendsBoth() {
        registry.report(1, 7, START);
        registry.report(1, 8, START.plusSeconds(1));
        registry.report(2, 7, START.plusSeconds(2));

        Map<Long, Set<Viewer>> groups = registry.snapshot().seminars().stream()
                .collect(Collectors.toMap(Seminar::seminarId, seminar -> Set.copyOf(seminar.viewers())));
        assertEquals(Map.of(
                1L, Set.of(new Viewer(7, START), new Viewer(8, START.plusSeconds(1))),
                2L, Set.of(new Viewer(7, START.plusSeconds(2)))), groups);
    }

    @Test
    void keepsOnlyTheLatestReportWhenUpdatesArriveOutOfOrder() {
        registry.report(1, 7, START);
        registry.report(1, 7, START.plusSeconds(20));
        registry.report(1, 7, START.plusSeconds(5));

        registry.expire(START.plusSeconds(35));

        Viewer latest = new Viewer(7, START.plusSeconds(20));
        assertEquals(List.of(new Seminar(1, List.of(latest))), registry.snapshot().seminars());
    }

    @Test
    void expiresEachViewerAtThirtySecondsAndRemovesEmptySeminars() {
        registry.report(1, 7, START);
        registry.report(1, 8, START.plusNanos(1));

        registry.expire(START.plusSeconds(30));
        Viewer active = new Viewer(8, START.plusNanos(1));
        assertEquals(List.of(new Seminar(1, List.of(active))), registry.snapshot().seminars());

        registry.expire(START.plusSeconds(30).plusNanos(1));
        assertEquals(new ActiveViewers(List.of()), registry.snapshot());
    }
}
