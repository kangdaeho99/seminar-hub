package com.seminarhub.monitoring;

import com.seminarhub.monitoring.model.ViewerRegistry;
import com.seminarhub.monitoring.tcp.InboundMetrics;
import com.seminarhub.monitoring.tcp.MonitoringChannelInitializer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class MonitoringApplication implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(MonitoringApplication.class.getName());

    private final ViewerRegistry registry = new ViewerRegistry();
    private final InboundMetrics metrics;
    private final EventLoopGroup bossGroup = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    private final EventLoopGroup workerGroup = new MultiThreadIoEventLoopGroup(NioIoHandler.newFactory());
    private final ChannelGroup subscribers;
    private final Channel serverChannel;

    public static void main(String[] args) throws InterruptedException {
        if (args.length > 2) {
            throw new IllegalArgumentException("Usage: MonitoringApplication [port [frame|decode|track]]");
        }
        int port = args.length == 0 ? 8080 : Integer.parseInt(args[0]);
        MonitoringMode mode = args.length < 2 ? MonitoringMode.TRACK
            : MonitoringMode.valueOf(args[1].toUpperCase(Locale.ROOT));
        try (MonitoringApplication server = start(port, mode)) {
            Runtime.getRuntime().addShutdownHook(new Thread(server::close, "monitoring-shutdown"));
            System.out.println("Listening on 127.0.0.1:" + server.port() + " mode=" + mode);
            server.printThroughput();
        }
    }

    public static MonitoringApplication start(int port) throws InterruptedException {
        return start(port, MonitoringMode.TRACK);
    }

    public static MonitoringApplication start(int port, MonitoringMode mode) throws InterruptedException {
        return new MonitoringApplication(port, mode);
    }

    private MonitoringApplication(int port, MonitoringMode mode) throws InterruptedException {
        metrics = new InboundMetrics(mode);
        EventLoop publisherLoop = workerGroup.next();
        subscribers = new DefaultChannelGroup(publisherLoop);
        try {
            serverChannel = new ServerBootstrap()
                .group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .option(ChannelOption.SO_BACKLOG, 1024)
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .childHandler(new MonitoringChannelInitializer(mode, metrics, registry, subscribers))
                .bind("127.0.0.1", port).sync().channel();
            if (mode == MonitoringMode.TRACK) {
                var publisher = publisherLoop.scheduleAtFixedRate(this::publishSnapshot, 1, 1, TimeUnit.SECONDS);
                serverChannel.closeFuture().addListener(ignored -> publisher.cancel(false));
            }
        } catch (Exception failure) {
            shutdownEventLoops();
            throw failure;
        }
    }

    public int port() {
        return ((InetSocketAddress) serverChannel.localAddress()).getPort();
    }

    public InboundMetrics.Counts counts() {
        return metrics.counts();
    }

    private void printThroughput() throws InterruptedException {
        long previousTime = System.nanoTime();
        long previousFrames = 0;
        while (!serverChannel.closeFuture().await(1, TimeUnit.SECONDS)) {
            var totals = counts();
            long now = System.nanoTime();
            double perSecond = (totals.frames() - previousFrames) * 1e9 / (now - previousTime);
            System.out.printf(Locale.ROOT,
                "connections=%d frames/s=%.1f frames=%d signals=%d updates=%d errors=%d%n",
                totals.connections(), perSecond, totals.frames(), totals.signals(), totals.updates(), totals.errors());
            previousTime = now;
            previousFrames = totals.frames();
        }
    }

    private void publishSnapshot() {
        try {
            registry.expire(Instant.now());
            if (!subscribers.isEmpty()) {
                subscribers.writeAndFlush(registry.snapshot().toMessage(), Channel::isWritable);
            }
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.ERROR, "Could not publish active viewers", failure);
        }
    }

    @Override
    public synchronized void close() {
        if (bossGroup.isShuttingDown()) {
            return;
        }
        serverChannel.close().syncUninterruptibly();
        shutdownEventLoops();
    }

    private void shutdownEventLoops() {
        bossGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        workerGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }
}
