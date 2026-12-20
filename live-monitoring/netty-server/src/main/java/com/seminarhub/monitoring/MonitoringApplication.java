package com.seminarhub.monitoring;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import com.seminarhub.monitoring.tcp.MonitoringChannelInitializer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.EventExecutorGroup;
import io.netty.util.concurrent.ScheduledFuture;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

public final class MonitoringApplication implements AutoCloseable {

    private final EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(6, NioIoHandler.newFactory());
    private final ChannelGroup channelGroupAll = new DefaultChannelGroup(eventLoopGroup.next(), true);
    private final ChannelGroup channelGroupSubscribers = new DefaultChannelGroup(eventLoopGroup.next());
    private final EventExecutorGroup eventExecutorGroupProcessing = new DefaultEventExecutorGroup(1);
    private final ViewerSignalStore viewerSignalStore = new ViewerSignalStore();

    public static void main(String[] args) throws InterruptedException {
        try (MonitoringApplication monitoringApplication = new MonitoringApplication()) {
            Channel channelServer = monitoringApplication.bind(8080);
            Runtime.getRuntime().addShutdownHook(new Thread(monitoringApplication::close));
            System.out.println("Netty TCP server listening on " + channelServer.localAddress());
            channelServer.closeFuture().sync();
        }
    }

    public Channel bind(int port) throws InterruptedException {
        Channel channelServer = new ServerBootstrap()
            .group(eventLoopGroup)
            .channelFactory(NioServerSocketChannel::new)
            .childHandler(new MonitoringChannelInitializer(
                channelGroupAll, channelGroupSubscribers, eventExecutorGroupProcessing, viewerSignalStore))
            .option(ChannelOption.SO_BACKLOG, 128)
            .childOption(ChannelOption.SO_KEEPALIVE, true)
            .childOption(ChannelOption.AUTO_READ, false)
            .bind("127.0.0.1", port).sync().channel();

        channelGroupAll.add(channelServer);
        ScheduledFuture<?> scheduledFutureSnapshot = eventExecutorGroupProcessing.scheduleAtFixedRate(
            this::publishViewerSignalSnapshot, 1, 1, TimeUnit.SECONDS);
        channelServer.closeFuture().addListener(ignored -> scheduledFutureSnapshot.cancel(false));
        return channelServer;
    }

    private void publishViewerSignalSnapshot() {
        ViewerSignalList viewerSignalList = viewerSignalStore.snapshotViewerSignals(Instant.now());
        channelGroupSubscribers.writeAndFlush(MonitoringMessage.newBuilder()
            .setViewerSignalList(viewerSignalList).build());
    }

    @Override
    public void close() {
        channelGroupAll.close().awaitUninterruptibly();
        eventExecutorGroupProcessing.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        eventLoopGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }
}
