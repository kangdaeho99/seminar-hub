package com.seminarhub.monitoring.mobile.tcp;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import io.netty.handler.codec.protobuf.ProtobufEncoder;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.EventExecutorGroup;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(MonitoringTcpProperties.class)
public final class MonitoringTcpClient {

    private final MonitoringTcpProperties tcp;
    private final ViewerSignalListHandler viewerSignalListHandler;
    private final EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    private final EventExecutorGroup processing = new DefaultEventExecutorGroup(1);

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        if (eventLoopGroup.isShuttingDown()) {
            return;
        }

        new Bootstrap()
            .group(eventLoopGroup)
            .channel(NioSocketChannel.class)
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10_000)
            .attr(ViewerSignalListHandler.PROCESSING, processing)
            .handler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(Channel client) {
                    client.pipeline().addLast(
                        new LengthFieldBasedFrameDecoder(
                            16 * 1024 * 1024 + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES),
                        new ProtobufDecoder(MonitoringMessage.getDefaultInstance()),
                        new LengthFieldPrepender(Integer.BYTES),
                        new ProtobufEncoder(),
                        new ReadTimeoutHandler(tcp.readTimeoutSeconds()),
                        viewerSignalListHandler);
                }
            })
            .connect(tcp.address(), tcp.port())
            .channel().closeFuture()
            .addListener(new ReconnectOnCloseListener(new Runnable() {
                @Override
                public void run() {
                    start();
                }
            }, tcp.reconnectDelaySeconds()));
    }

    @PreDestroy
    void shutdown() {
        eventLoopGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        processing.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }
}
