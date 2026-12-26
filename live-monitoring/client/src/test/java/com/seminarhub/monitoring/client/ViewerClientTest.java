package com.seminarhub.monitoring.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ViewerClientTest {

    @Test
    @Timeout(30)
    void reusesEachViewerConnectionBeyondTenSignals() throws Exception {
        int viewers = 10_000;
        try (ExecutorService executorService = Executors.newSingleThreadExecutor();
             ServerSocket serverSocket = new ServerSocket(8080, 128, InetAddress.getByName("127.0.0.1"))) {
            serverSocket.setSoTimeout(5000);
            Future<Void> futureClient = executorService.submit(() -> {
                ViewerClient.main(new String[0]);
                return null;
            });
            List<Socket> listConnections = new ArrayList<>();
            try {
                for (int i = 0; i < viewers; i++) {
                    listConnections.add(serverSocket.accept());
                }
                Set<Long> setMemberIds = new HashSet<>();
                for (Socket socket : listConnections) {
                    socket.setSoTimeout(2000);
                    DataInputStream dataInputStream = new DataInputStream(socket.getInputStream());
                    ViewerSignal viewerSignal = readSignal(dataInputStream);
                    assertEquals(viewerSignal.getMemberId(), viewerSignal.getSeminarId());
                    setMemberIds.add(viewerSignal.getMemberId());
                    for (int round = 1; round < 12; round++) {
                        assertEquals(viewerSignal, readSignal(dataInputStream));
                    }
                }
                for (long memberId = 1; memberId <= viewers; memberId++) {
                    assertTrue(setMemberIds.contains(memberId));
                }
            } finally {
                futureClient.cancel(true);
                for (Socket socket : listConnections) {
                    socket.close();
                }
            }
        }
    }

    private static ViewerSignal readSignal(DataInputStream dataInputStream) throws IOException {
        byte[] body = dataInputStream.readNBytes(dataInputStream.readInt());
        return MonitoringMessage.parseFrom(body).getViewerSignal();
    }
}
