package com.seminarhub.monitoring.mobile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.SeminarViewers;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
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

    private final ViewerFeed viewerFeed = new ViewerFeed();

    @Test
    void resubscribesAfterInvalidInputAndReplacesLargeSignalListsWithEmptyOnes() throws Exception {
        try (ServerSocket serverSocket = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            serverSocket.setSoTimeout(5_000);
            MonitoringSubscriber monitoringSubscriber = new MonitoringSubscriber(serverSocket.getLocalPort(), viewerFeed);
            MonitoringMessage monitoringMessageEmptyList = MonitoringMessage.newBuilder()
                .setViewerSignalList(ViewerSignalList.getDefaultInstance()).build();
            try {
                monitoringSubscriber.start();
                monitoringSubscriber.start();
                try (Socket socketFirst = serverSocket.accept()) {
                    expectSubscription(socketFirst);
                    assertEquals(new ViewerStatus(7, false, null), viewerFeed.current(7));
                    ViewerSignalList.Builder viewerSignalListBuilder = ViewerSignalList.newBuilder();
                    SeminarViewers.Builder seminarViewersBuilder = viewerSignalListBuilder.addSeminarsBuilder()
                        .setSeminarId(7);
                    for (int memberId = 1; memberId <= 10_000; memberId++) {
                        seminarViewersBuilder.addMemberIds(memberId);
                    }
                    viewerSignalListBuilder.addSeminarsBuilder().setSeminarId(8).addMemberIds(1);
                    MonitoringMessage monitoringMessageLargeList = MonitoringMessage.newBuilder()
                        .setViewerSignalList(viewerSignalListBuilder).build();
                    assertTrue(monitoringMessageLargeList.getSerializedSize() > 16_384);
                    send(socketFirst, monitoringMessageLargeList);
                    awaitCount(10_000);
                    assertEquals(new ViewerStatus(8, true, 1), viewerFeed.current(8));
                    send(socketFirst, monitoringMessageEmptyList);
                    awaitCount(0);
                    assertEquals(new ViewerStatus(8, true, 0), viewerFeed.current(8));
                    send(socketFirst, MonitoringMessage.newBuilder()
                        .setViewerSignal(ViewerSignal.getDefaultInstance()).build());
                    assertEquals(-1, socketFirst.getInputStream().read());
                    awaitCount(null);
                }
                try (Socket socketSecond = serverSocket.accept()) {
                    expectSubscription(socketSecond);
                    send(socketSecond, monitoringMessageEmptyList);
                    awaitCount(0);
                    monitoringSubscriber.stop();
                    assertFalse(monitoringSubscriber.isRunning());
                    assertEquals(-1, socketSecond.getInputStream().read());
                    ResponseStatusException responseStatusException = assertThrows(
                        ResponseStatusException.class, () -> viewerFeed.subscribe(7));
                    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, responseStatusException.getStatusCode());
                }
            } finally {
                monitoringSubscriber.destroy();
            }
        }
    }

    private static void expectSubscription(Socket socket) throws IOException {
        socket.setSoTimeout(3_000);
        DataInputStream dataInputStream = new DataInputStream(socket.getInputStream());
        assertEquals(2, dataInputStream.readInt());
        assertTrue(MonitoringMessage.parseFrom(dataInputStream.readNBytes(2)).hasSubscribe());
    }

    private static void send(Socket socket, MonitoringMessage monitoringMessage) throws IOException {
        DataOutputStream dataOutputStream = new DataOutputStream(socket.getOutputStream());
        dataOutputStream.writeInt(monitoringMessage.getSerializedSize());
        monitoringMessage.writeTo(dataOutputStream);
    }

    private void awaitCount(Integer count) throws InterruptedException {
        ViewerStatus viewerStatusExpected = new ViewerStatus(7, count != null, count);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!viewerStatusExpected.equals(viewerFeed.current(7)) && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertEquals(viewerStatusExpected, viewerFeed.current(7));
    }
}
