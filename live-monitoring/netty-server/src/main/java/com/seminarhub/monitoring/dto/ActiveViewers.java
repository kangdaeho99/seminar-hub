package com.seminarhub.monitoring.dto;

import com.google.protobuf.Timestamp;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSnapshot;
import java.time.Instant;
import java.util.List;

public record ActiveViewers(List<Seminar> seminars) {

    public record Seminar(long seminarId, List<Viewer> viewers) {}

    public record Viewer(long memberId, Instant receivedAt) {}

    public MonitoringMessage toMessage() {
        var snapshot = ViewerSnapshot.newBuilder();
        for (Seminar seminar : seminars) {
            var group = snapshot.addSeminarsBuilder().setSeminarId(seminar.seminarId());
            for (Viewer viewer : seminar.viewers()) {
                Instant receivedAt = viewer.receivedAt();
                group.addViewersBuilder()
                    .setMemberId(viewer.memberId())
                    .setReceivedAt(Timestamp.newBuilder()
                        .setSeconds(receivedAt.getEpochSecond())
                        .setNanos(receivedAt.getNano()));
            }
        }
        return MonitoringMessage.newBuilder().setSnapshot(snapshot).build();
    }
}
