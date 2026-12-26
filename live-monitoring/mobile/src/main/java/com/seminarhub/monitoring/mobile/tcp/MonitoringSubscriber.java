package com.seminarhub.monitoring.mobile.tcp;

import com.seminarhub.monitoring.mobile.tcp.handler.ViewerSignalListHandler;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.Subscribe;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import io.netty.handler.codec.protobuf.ProtobufEncoder;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class MonitoringSubscriber {

    @Value("${monitoring.tcp.port}")
    private int tcpPort;

    private final EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    private final ViewerSignalListHandler viewerSignalListHandler;

    @EventListener(ApplicationReadyEvent.class)
    void subscribe() throws InterruptedException {
        Channel channel = new Bootstrap()
            .group(eventLoopGroup)
            .channel(NioSocketChannel.class)
            .handler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(Channel client) {
                    client.pipeline().addLast(
                        new LengthFieldBasedFrameDecoder(
                            16 * 1024 * 1024 + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES),
                        new ProtobufDecoder(MonitoringMessage.getDefaultInstance()),
                        new LengthFieldPrepender(Integer.BYTES),
                        new ProtobufEncoder(),
                        viewerSignalListHandler);
                }
            })
            .connect("127.0.0.1", tcpPort).sync().channel();

        MonitoringMessage subscription = MonitoringMessage.newBuilder()
            .setSubscribe(Subscribe.getDefaultInstance())
            .build();
        channel.writeAndFlush(subscription).sync();
    }

    @PreDestroy
    void shutdown() {
        eventLoopGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }
}
