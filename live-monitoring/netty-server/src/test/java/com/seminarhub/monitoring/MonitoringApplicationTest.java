package com.seminarhub.monitoring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.Subscribe;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import io.netty.channel.Channel;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class MonitoringApplicationTest {

    @Test
    @Timeout(10)
    void sendsTheSameSignalListToBothSubscribers() throws Exception {
        try (MonitoringApplication monitoringApplication = new MonitoringApplication()) {
            Channel channelServer = monitoringApplication.bind(0);
            InetSocketAddress inetSocketAddress = (InetSocketAddress) channelServer.localAddress();
            try (Socket socketFirst = new Socket(inetSocketAddress.getAddress(), inetSocketAddress.getPort());
                 Socket socketSecond = new Socket(inetSocketAddress.getAddress(), inetSocketAddress.getPort());
                 Socket socketPublisher = new Socket(inetSocketAddress.getAddress(), inetSocketAddress.getPort())) {
                DataInputStream dataInputStreamFirst = subscribe(socketFirst);
                DataInputStream dataInputStreamSecond = subscribe(socketSecond);

                OutputStream outputStream = socketPublisher.getOutputStream();
                byte[] signal = signal(13);
                outputStream.write(signal, 0, 2);
                assertEquals(0, readSignalList(dataInputStreamFirst).getSeminarsCount());
                assertEquals(0, readSignalList(dataInputStreamSecond).getSeminarsCount());

                byte[] next = signal(21);
                ByteBuffer byteBufferBatch = ByteBuffer.allocate(signal.length - 2 + next.length);
                byteBufferBatch.put(signal, 2, signal.length - 2).put(next);
                outputStream.write(byteBufferBatch.array());

                ViewerSignalList viewerSignalList = readSignalList(dataInputStreamFirst);
                assertEquals(viewerSignalList, readSignalList(dataInputStreamSecond));
                assertEquals(1, viewerSignalList.getSeminarsCount());
                assertEquals(7, viewerSignalList.getSeminars(0).getSeminarId());
                assertEquals(List.of(13L, 21L), viewerSignalList.getSeminars(0).getMemberIdsList());
            }
        }
    }

    private static DataInputStream subscribe(Socket socket) throws IOException {
        MonitoringMessage monitoringMessage = MonitoringMessage.newBuilder()
            .setSubscribe(Subscribe.getDefaultInstance()).build();
        socket.getOutputStream().write(encode(monitoringMessage));
        return new DataInputStream(socket.getInputStream());
    }

    private static byte[] signal(long memberId) {
        ViewerSignal viewerSignal = ViewerSignal.newBuilder().setSeminarId(7).setMemberId(memberId).build();
        return encode(MonitoringMessage.newBuilder().setViewerSignal(viewerSignal).build());
    }

    private static byte[] encode(MonitoringMessage monitoringMessage) {
        byte[] body = monitoringMessage.toByteArray();
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(body.length).put(body).array();
    }

    private static ViewerSignalList readSignalList(DataInputStream dataInputStream) throws IOException {
        int length = dataInputStream.readInt();
        return MonitoringMessage.parseFrom(dataInputStream.readNBytes(length)).getViewerSignalList();
    }
}
