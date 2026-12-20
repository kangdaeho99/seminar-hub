package com.seminarhub.monitoring.client;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;

public record ViewerClient(int viewers, int intervalMs, int durationSeconds, int port) {

    public ViewerClient {
        if (viewers < 1 || intervalMs < 1 || intervalMs > SECONDS.toMillis(durationSeconds)
                || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Expected positive viewers, interval <= duration and port 1..65535");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args.length != 3 && args.length != 4) {
            throw new IllegalArgumentException("Usage: ViewerClient [viewers intervalMs durationSeconds [port]]");
        }
        var client = args.length == 0 ? new ViewerClient(100, 1000, 10, 8080)
                : new ViewerClient(Integer.parseInt(args[0]), Integer.parseInt(args[1]),
                    Integer.parseInt(args[2]), args.length == 4 ? Integer.parseInt(args[3]) : 8080);
        client.run();
    }

    long run() throws Exception {
        var target = new InetSocketAddress("127.0.0.1", port);
        var start = new CompletableFuture<Long>();
        var sent = new LongAdder();
        var senders = new ArrayList<Future<Void>>();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                // Establish connections before measuring so handshakes do not inflate the first interval.
                for (int i = 0; i < viewers; i++) {
                    byte[] frame = signalFrame(i + 1);
                    long offset = MILLISECONDS.toNanos(intervalMs) / viewers * i;
                    var socket = new Socket();
                    socket.connect(target, 3000);
                    senders.add(workers.submit(() -> {
                        try (socket) {
                            send(socket.getOutputStream(), frame, start.get(), offset, sent);
                        }
                        return null;
                    }));
                }
                System.out.printf("Connected to %s viewers=%d intervalMs=%d durationSeconds=%d%n",
                        target, viewers, intervalMs, durationSeconds);
                start.complete(System.nanoTime());
                workers.shutdown();
                if (!workers.awaitTermination(durationSeconds + 5L, SECONDS)) {
                    throw new TimeoutException("Senders did not finish within the test window");
                }
                for (var sender : senders) {
                    sender.get();
                }
            } finally {
                workers.shutdownNow();
            }
        } finally {
            System.out.printf("sent=%d%n", sent.sum());
        }
        return sent.sum();
    }

    private void send(OutputStream out, byte[] frame, long start, long offset, LongAdder sent)
            throws IOException, InterruptedException {
        long interval = MILLISECONDS.toNanos(intervalMs);
        long end = start + SECONDS.toNanos(durationSeconds);
        for (long next = start + offset; next < end; next += interval) {
            NANOSECONDS.sleep(next - System.nanoTime());
            out.write(frame);
            sent.increment();
            // Skip missed intervals instead of sending a burst after a stalled write.
            next += (System.nanoTime() - next) / interval * interval;
        }
        NANOSECONDS.sleep(end - System.nanoTime());
    }

    private static byte[] signalFrame(long memberId) {
        byte[] body = MonitoringMessage.newBuilder()
                .setSignal(ViewerSignal.newBuilder().setSeminarId(1).setMemberId(memberId))
                .build().toByteArray();
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(body.length).put(body).array();
    }
}
