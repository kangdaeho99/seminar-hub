package com.seminarhub.monitoring.mobile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSnapshot;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Timeout(15)
class MonitoringSubscriberTest {

    private final ViewerFeed feed = new ViewerFeed();

    @Test
    void resubscribesAfterInvalidInputAndReplacesLargeSnapshotsWithEmptyOnes() throws Exception {
        try (var server = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5_000);
            var subscriber = new MonitoringSubscriber("127.0.0.1", server.getLocalPort(), feed);
            try {
                subscriber.start();
                subscriber.start();
                try (var first = server.accept()) {
                    expectSubscription(first);
                    assertEquals(new ViewerStatus(7, false, null), feed.current(7));
                    var snapshot = ViewerSnapshot.newBuilder();
                    var seminar = snapshot.addSeminarsBuilder().setSeminarId(7);
                    for (int memberId = 1; memberId <= 5_000; memberId++) {
                        seminar.addViewersBuilder().setMemberId(memberId);
                    }
                    assertTrue(snapshot.build().getSerializedSize() > 16_384);
                    send(first, MonitoringMessage.newBuilder().setSnapshot(snapshot).build());
                    awaitCount(5_000);
                    send(first, MonitoringMessage.newBuilder().setSnapshot(ViewerSnapshot.getDefaultInstance()).build());
                    awaitCount(0);
                    send(first, MonitoringMessage.newBuilder().setSignal(ViewerSignal.getDefaultInstance()).build());
                    assertEquals(-1, first.getInputStream().read());
                    awaitCount(null);
                }
                try (var second = server.accept()) {
                    expectSubscription(second);
                    send(second, MonitoringMessage.newBuilder().setSnapshot(ViewerSnapshot.getDefaultInstance()).build());
                    awaitCount(0);
                    subscriber.stop();
                    assertFalse(subscriber.isRunning());
                    assertEquals(-1, second.getInputStream().read());
                    var error = assertThrows(ResponseStatusException.class, () -> feed.subscribe(7));
                    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
                }
            } finally {
                subscriber.destroy();
            }
        }
    }

    private static void expectSubscription(Socket socket) throws IOException {
        socket.setSoTimeout(3_000);
        var input = new DataInputStream(socket.getInputStream());
        assertEquals(2, input.readInt());
        assertTrue(MonitoringMessage.parseFrom(input.readNBytes(2)).hasSubscribe());
    }

    private static void send(Socket socket, MonitoringMessage message) throws IOException {
        var output = new DataOutputStream(socket.getOutputStream());
        output.writeInt(message.getSerializedSize());
        message.writeTo(output);
    }

    private void awaitCount(Integer count) throws InterruptedException {
        var expected = new ViewerStatus(7, count != null, count);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!expected.equals(feed.current(7)) && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertEquals(expected, feed.current(7));
    }
}
