package com.seminarhub.monitoring.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ViewerClientTest {

    @Test
    @Timeout(10)
    void sendsTwoFramedSignalsPerPersistentViewerConnection() throws Exception {
        try (var listener = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            listener.setSoTimeout(2000);
            assertEquals(4, new ViewerClient(2, 500, 1, listener.getLocalPort()).run());
            var memberIds = new HashSet<Long>();
            for (int i = 0; i < 2; i++) {
                try (var socket = listener.accept()) {
                    socket.setSoTimeout(2000);
                    var input = new DataInputStream(socket.getInputStream());
                    var signal = readSignal(input);
                    assertEquals(1, signal.getSeminarId());
                    memberIds.add(signal.getMemberId());
                    assertEquals(signal, readSignal(input));
                    assertEquals(-1, input.read());
                }
            }
            assertEquals(Set.of(1L, 2L), memberIds);
        }
    }

    private static ViewerSignal readSignal(DataInputStream input) throws IOException {
        byte[] body = input.readNBytes(input.readInt());
        return MonitoringMessage.parseFrom(body).getSignal();
    }

    @Test
    void rejectsInvalidLoadBeforeConnecting() {
        assertThrows(IllegalArgumentException.class, () -> new ViewerClient(0, 100, 1, 8080));
        assertThrows(IllegalArgumentException.class, () -> new ViewerClient(1, 0, 1, 8080));
        assertThrows(IllegalArgumentException.class, () -> new ViewerClient(1, 100, 0, 8080));
        assertThrows(IllegalArgumentException.class, () -> new ViewerClient(1, 100, 1, 65536));
    }
}
