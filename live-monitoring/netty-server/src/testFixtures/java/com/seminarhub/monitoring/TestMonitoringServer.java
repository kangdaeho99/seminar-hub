package com.seminarhub.monitoring;

import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class TestMonitoringServer implements AutoCloseable {

    private final InetSocketAddress address = new InetSocketAddress("127.0.0.1", 8080);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public TestMonitoringServer() throws Exception {
        // 이미 실행 중인 서버에 테스트 신호를 보내지 않도록 먼저 확인한다.
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(address);
        }
        Callable<Void> startServer = new Callable<>() {
            @Override
            public Void call() throws InterruptedException {
                NettyServerApplication.main(new String[0]);
                return null;
            }
        };
        Future<Void> server = executor.submit(startServer);
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!server.isDone() && System.nanoTime() < deadline) {
                try (Socket probe = new Socket()) {
                    probe.connect(address, 100);
                    return;
                } catch (ConnectException | SocketTimeoutException ignored) {
                    Thread.sleep(20);
                }
            }
            if (server.isDone()) {
                server.get();
            }
            throw new IllegalStateException("Monitoring server did not start on " + address);
        } catch (Exception exception) {
            close();
            throw exception;
        }
    }

    public InetSocketAddress address() {
        return address;
    }

    @Override
    public void close() {
        executor.shutdownNow();
        executor.close();
    }
}
