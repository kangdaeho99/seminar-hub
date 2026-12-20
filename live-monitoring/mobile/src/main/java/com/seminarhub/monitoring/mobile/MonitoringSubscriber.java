package com.seminarhub.monitoring.mobile;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.Subscribe;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import io.netty.handler.codec.protobuf.ProtobufEncoder;
import io.netty.handler.timeout.ReadTimeoutHandler;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
final class MonitoringSubscriber implements SmartLifecycle {

    private final EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(6, NioIoHandler.newFactory());
    private final EventLoop eventLoop = eventLoopGroup.next();
    private final Bootstrap bootstrap;
    private final ViewerFeed viewerFeed;

    // Connect, retry and shutdown all run on the same event loop.
    private volatile boolean running;
    private Channel channelSubscription;
    private ScheduledFuture<?> scheduledFutureReconnect;

    MonitoringSubscriber(@Value("${monitoring.tcp.port:8080}") int port, ViewerFeed viewerFeed) {
        this.viewerFeed = viewerFeed;
        bootstrap = new Bootstrap()
            .group(eventLoop)
            .channelFactory(NioSocketChannel::new)
            .remoteAddress("127.0.0.1", port)
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3_000)
            .handler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(Channel channelClient) {
                    channelClient.pipeline().addLast(
                        new LengthFieldBasedFrameDecoder(
                            16 * 1024 * 1024 + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES),
                        new ProtobufDecoder(MonitoringMessage.getDefaultInstance()),
                        new LengthFieldPrepender(Integer.BYTES),
                        new ProtobufEncoder(),
                        new ReadTimeoutHandler(10),
                        new ViewerSignalListHandler());
                }
            });
    }

    @Override
    public void start() {
        eventLoop.submit(() -> {
            if (!running) {
                viewerFeed.open();
                running = true;
                connect();
            }
        }).syncUninterruptibly();
    }

    private void connect() {
        scheduledFutureReconnect = null;
        Channel channelCurrent = bootstrap.connect().addListener(ChannelFutureListener.CLOSE_ON_FAILURE).channel();
        channelSubscription = channelCurrent;
        channelCurrent.closeFuture().addListener(ignored -> {
            if (running && channelSubscription == channelCurrent) {
                channelSubscription = null;
                viewerFeed.disconnected();
                scheduledFutureReconnect = eventLoop.schedule(this::connect, 1, TimeUnit.SECONDS);
            }
        });
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void stop() {
        eventLoop.submit(() -> {
            running = false;
            if (scheduledFutureReconnect != null) {
                scheduledFutureReconnect.cancel(false);
                scheduledFutureReconnect = null;
            }
            if (channelSubscription != null) {
                channelSubscription.close();
                channelSubscription = null;
            }
            viewerFeed.close();
        }).syncUninterruptibly();
    }

    @PreDestroy
    void destroy() {
        if (running) {
            stop();
        }
        eventLoopGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }

    private final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {
        @Override
        public void channelActive(ChannelHandlerContext channelHandlerContext) {
            channelHandlerContext.writeAndFlush(MonitoringMessage.newBuilder()
                .setSubscribe(Subscribe.getDefaultInstance()).build())
                .addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext channelHandlerContext, MonitoringMessage monitoringMessage) {
            if (!monitoringMessage.hasViewerSignalList()) {
                channelHandlerContext.close();
                return;
            }
            if (channelHandlerContext.channel() == channelSubscription && channelSubscription.isActive()) {
                viewerFeed.receive(monitoringMessage.getViewerSignalList());
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext channelHandlerContext, Throwable throwableCause) {
            channelHandlerContext.close();
        }
    }
}
