package com.seminarhub.monitoring.client;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.MonitoringMessageEncoder;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.PooledByteBufAllocator;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class ViewerClient {

    public static void main(String[] args) throws InterruptedException {
        int viewers = 10_000;
        EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(6, NioIoHandler.newFactory());
        MonitoringMessageEncoder encoder = new MonitoringMessageEncoder();
        Bootstrap bootstrap = new Bootstrap()
            .group(eventLoopGroup)
            .channelFactory(NioSocketChannel::new)
            .option(ChannelOption.ALLOCATOR, PooledByteBufAllocator.DEFAULT)
            .remoteAddress("127.0.0.1", 8080)
            .handler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(Channel channelClient) {
                    channelClient.pipeline().addLast(encoder);
                }
            });

        try {
            Map<Channel, MonitoringMessage> mapViewerSignals = new LinkedHashMap<>();
            for (int memberId = 1; memberId <= viewers; memberId++) {
                Channel channelViewer = bootstrap.connect().sync().channel();
                mapViewerSignals.put(channelViewer, MonitoringMessage.newBuilder()
                    .setViewerSignal(ViewerSignal.newBuilder().setSeminarId(memberId).setMemberId(memberId)).build());
            }

            while (!Thread.currentThread().isInterrupted()) {
                long startedAt = System.nanoTime();
                mapViewerSignals.forEach(Channel::writeAndFlush);
                long elapsed = System.nanoTime() - startedAt;
                TimeUnit.NANOSECONDS.sleep(TimeUnit.MILLISECONDS.toNanos(100) - elapsed);
            }
        } finally {
            eventLoopGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }
}


