package com.seminarhub.monitoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.protobuf.ByteString;
import com.google.protobuf.UnknownFieldSet;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.SubscribeActiveViewers;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSnapshot;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
class MonitoringApplicationTest {

    private static final int MAX_PAYLOAD_BYTES = 16 * 1024;

    @Test
    void frameModeCountsCompleteFramesWithoutParsingTheirBody() throws Exception {
        try (var server = MonitoringApplication.start(0, MonitoringMode.FRAME);
             var publisher = connect(server)) {
            var output = publisher.getOutputStream();
            output.write(frame(new byte[] {0x0a, 0x02, 0x08}));
            output.write(frame(signal(7, 42)));
            output.write(new byte[Integer.BYTES]); // A zero length is invalid even in frame mode.
            assertEquals(-1, publisher.getInputStream().read());
            var counts = server.counts();
            assertEquals(2, counts.frames());
            assertEquals(0, counts.signals());
            assertEquals(0, counts.updates());
            assertEquals(1, counts.errors());
        }
    }

    @Test
    void decodeModeValidatesSignalsWithoutRecordingState() throws Exception {
        try (var server = MonitoringApplication.start(0, MonitoringMode.DECODE);
             var publisher = connect(server)) {
            var output = publisher.getOutputStream();
            output.write(frame(signal(7, 42)));
            output.write(frame(signal(7, 0)));
            assertEquals(-1, publisher.getInputStream().read());
            var counts = server.counts();
            assertEquals(2, counts.frames());
            assertEquals(1, counts.signals());
            assertEquals(0, counts.updates());
            assertEquals(1, counts.errors());
        }
    }

    @Test
    void publishesCompleteReportsToBothSubscribersAcrossSplitAndCoalescedWrites() throws Exception {
        try (var server = MonitoringApplication.start(0);
             var first = connect(server);
             var second = connect(server);
             var publisher = connect(server)) {
            var readers = List.of(subscribe(first), subscribe(second));
            byte[] firstReport = frame(signal(7, 13));
            var output = publisher.getOutputStream();
            output.write(firstReport, 0, 2);
            for (var reader : readers) {
                assertEquals(0, readSnapshot(reader).getSeminarsCount());
            }

            int split = firstReport.length - 1;
            output.write(firstReport, 2, split - 2);
            for (var reader : readers) {
                assertEquals(0, readSnapshot(reader).getSeminarsCount());
            }

            var batch = new ByteArrayOutputStream();
            batch.write(firstReport, split, firstReport.length - split);
            batch.writeBytes(frame(signal(7, 21)));
            batch.writeBytes(frame(signal(7, 34)));
            Instant sentAt = Instant.now();
            batch.writeTo(output);

            for (var reader : readers) {
                var seminar = awaitSeminar(reader, 3);
                assertEquals(7, seminar.getSeminarId());
                var viewers = seminar.getViewersList();
                assertEquals(List.of(13L, 21L, 34L), viewers.stream()
                    .map(ViewerSnapshot.Viewer::getMemberId).sorted().toList());
                for (var viewer : viewers) {
                    assertTrue(viewer.hasReceivedAt());
                    var timestamp = viewer.getReceivedAt();
                    assertTrue(timestamp.getNanos() >= 0 && timestamp.getNanos() < 1_000_000_000);
                    Instant receivedAt = Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
                    assertTrue(!receivedAt.isBefore(sentAt) && !receivedAt.isAfter(Instant.now()));
                }
            }
            var counts = server.counts();
            assertEquals(5, counts.frames()); // Two subscriptions and three reports.
            assertEquals(3, counts.signals());
            assertEquals(3, counts.updates());
            assertEquals(0, counts.errors());
        }
    }

    @Test
    void closesOnlyTheOffendingConnectionOnInvalidInput() throws Exception {
        try (var server = MonitoringApplication.start(0);
             var subscriber = connect(server);
             var publisher = connect(server)) {
            var reader = subscribe(subscriber);
            for (byte[] invalid : List.of(
                frame(new byte[] {0x0a, 0x02, 0x08}), // Truncated signal inside a complete TCP frame.
                frame(new byte[] {0x22, 0x00}), // Unknown field only, no recognized payload.
                frame(MonitoringMessage.newBuilder().setSnapshot(ViewerSnapshot.getDefaultInstance()).build()),
                frame(signal(0, 1)),
                frame(signal(7, 0)),
                frame(signal(-1, 1)),
                frame(signal(7, -1)),
                new byte[Integer.BYTES],
                ByteBuffer.allocate(Integer.BYTES).putInt(MAX_PAYLOAD_BYTES + 1).array())) {
                try (var offender = connect(server)) {
                    offender.getOutputStream().write(invalid);
                    assertEquals(-1, offender.getInputStream().read());
                }
            }

            var report = signal(7, 42);
            // An unknown bytes field adds a one-byte tag and a two-byte varint length.
            int padding = MAX_PAYLOAD_BYTES - report.getSerializedSize() - 3;
            var extra = UnknownFieldSet.newBuilder()
                .mergeLengthDelimitedField(15, ByteString.copyFrom(new byte[padding])).build();
            var maxReport = report.toBuilder().setUnknownFields(extra).build();
            assertEquals(MAX_PAYLOAD_BYTES, maxReport.getSerializedSize());
            publisher.getOutputStream().write(frame(maxReport));
            var seminar = awaitSeminar(reader, 1);
            assertEquals(7, seminar.getSeminarId());
            assertEquals(42, seminar.getViewers(0).getMemberId());
        }
    }

    private static Socket connect(MonitoringApplication server) throws IOException {
        var socket = new Socket();
        socket.connect(new InetSocketAddress("127.0.0.1", server.port()), 2_000);
        socket.setSoTimeout(4_000);
        return socket;
    }

    private static MonitoringMessage signal(long seminarId, long memberId) {
        return MonitoringMessage.newBuilder()
            .setSignal(ViewerSignal.newBuilder().setSeminarId(seminarId).setMemberId(memberId))
            .build();
    }

    private static byte[] frame(MonitoringMessage message) {
        return frame(message.toByteArray());
    }

    private static byte[] frame(byte[] body) {
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(body.length).put(body).array();
    }

    private static DataInputStream subscribe(Socket socket) throws IOException {
        var request = MonitoringMessage.newBuilder().setSubscribe(SubscribeActiveViewers.getDefaultInstance()).build();
        socket.getOutputStream().write(frame(request));
        return new DataInputStream(socket.getInputStream());
    }

    private static ViewerSnapshot readSnapshot(DataInputStream reader) throws IOException {
        int length = reader.readInt();
        assertTrue(length > 0 && length < 1_048_576, "Unexpected snapshot length: " + length);
        byte[] bytes = new byte[length];
        reader.readFully(bytes);
        var message = MonitoringMessage.parseFrom(bytes);
        assertTrue(message.hasSnapshot());
        return message.getSnapshot();
    }

    private static ViewerSnapshot.Seminar awaitSeminar(DataInputStream reader, int viewerCount) throws IOException {
        for (int i = 0; i < 4; i++) {
            var snapshot = readSnapshot(reader);
            if (snapshot.getSeminarsCount() == 1 && snapshot.getSeminars(0).getViewersCount() == viewerCount) {
                return snapshot.getSeminars(0);
            }
        }
        return fail("No snapshot with " + viewerCount + " viewers");
    }
}
