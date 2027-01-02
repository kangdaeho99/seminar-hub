package com.seminarhub.monitoring;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.MonitoringMessageEncoder;
import com.seminarhub.monitoring.protocol.ViewerSignalList;
import com.seminarhub.monitoring.tcp.handler.ViewerSignalHandler;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.PooledByteBufAllocator;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

public final class NettyServerApplication {

    public static void main(String[] args) throws InterruptedException {
        EventLoopGroup eventLoops = new MultiThreadIoEventLoopGroup(12, NioIoHandler.newFactory());
        try {
            EventLoop processing = eventLoops.next();
            ChannelGroup subscribers = new DefaultChannelGroup(processing);
            ViewerSignalStore store = new ViewerSignalStore();
            PooledByteBufAllocator allocator = PooledByteBufAllocator.DEFAULT;

            Channel server = new ServerBootstrap()
                .group(eventLoops)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<>() {
                    @Override
                    protected void initChannel(Channel client) {
                        client.pipeline().addLast(
                            new LengthFieldBasedFrameDecoder(
                                64 * 1024 + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES),
                            new ProtobufDecoder(MonitoringMessage.getDefaultInstance()),
                            new ViewerSignalHandler(store, subscribers, processing));
                    }
                })
                .childOption(ChannelOption.AUTO_READ, true)
                .childOption(ChannelOption.ALLOCATOR, allocator)
                .bind("127.0.0.1", 8080).sync().channel();

            processing.scheduleAtFixedRate(new Runnable() {
                @Override
                public void run() {
                    ViewerSignalList signals = store.snapshotViewerSignals(Instant.now());
                    MonitoringMessage snapshot = MonitoringMessage.newBuilder()
                        .setViewerSignalList(signals)
                        .build();
                    ByteBuf frame = MonitoringMessageEncoder.encodeFrame(allocator, snapshot);
                    // ChannelGroup이 채널마다 retainedDuplicate()로 같은 프레임을 공유한다.
                    subscribers.writeAndFlush(frame);
                }
            }, 1, 1, TimeUnit.SECONDS);

            System.out.println("Netty TCP server listening on " + server.localAddress());
            server.closeFuture().sync();
        } finally {
            eventLoops.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }
}
