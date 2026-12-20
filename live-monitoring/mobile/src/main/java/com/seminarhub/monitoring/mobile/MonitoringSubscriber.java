package com.seminarhub.monitoring.mobile;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.SubscribeActiveViewers;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
final class MonitoringSubscriber implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MonitoringSubscriber.class);
    private static final int MAX_SNAPSHOT_BYTES = 16 * 1024 * 1024;
    private static final MonitoringMessage SUBSCRIBE = MonitoringMessage.newBuilder()
        .setSubscribe(SubscribeActiveViewers.getDefaultInstance()).build();

    private final MultiThreadIoEventLoopGroup group = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    private final EventLoop loop = group.next();
    private final Bootstrap bootstrap;
    private final ViewerFeed feed;

    // Connect, retry and shutdown all run on the same event loop.
    private volatile boolean running;
    private Channel channel;
    private ScheduledFuture<?> retry;

    MonitoringSubscriber(@Value("${monitoring.tcp.host}") String host,
                         @Value("${monitoring.tcp.port}") int port, ViewerFeed feed) {
        this.feed = feed;
        bootstrap = new Bootstrap()
            .group(loop)
            .channel(NioSocketChannel.class)
            .remoteAddress(host, port)
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3_000)
            .handler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(Channel ch) {
                    ch.pipeline()
                        .addLast(new LengthFieldBasedFrameDecoder(
                            MAX_SNAPSHOT_BYTES + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES))
                        .addLast(new ReadTimeoutHandler(10))
                        .addLast(new ProtobufDecoder(MonitoringMessage.getDefaultInstance()))
                        .addLast(new LengthFieldPrepender(Integer.BYTES))
                        .addLast(new ProtobufEncoder())
                        .addLast(new SnapshotHandler());
                }
            });
    }

    @Override
    public void start() {
        loop.submit(() -> {
            if (!running) {
                feed.open();
                running = true;
                connect();
            }
        }).syncUninterruptibly();
    }

    private void connect() {
        retry = null;
        Channel current = bootstrap.connect().addListener(ChannelFutureListener.CLOSE_ON_FAILURE).channel();
        channel = current;
        current.closeFuture().addListener(ignored -> {
            if (running && channel == current) {
                channel = null;
                feed.disconnected();
                retry = loop.schedule(this::connect, 1, TimeUnit.SECONDS);
            }
        });
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void stop() {
        loop.submit(() -> {
            running = false;
            if (retry != null) {
                retry.cancel(false);
                retry = null;
            }
            if (channel != null) {
                channel.close();
                channel = null;
            }
            feed.close();
        }).syncUninterruptibly();
    }

    @PreDestroy
    void destroy() {
        if (running) {
            stop();
        }
        group.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }

    private final class SnapshotHandler extends SimpleChannelInboundHandler<MonitoringMessage> {
        private boolean received;

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            ctx.writeAndFlush(SUBSCRIBE).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, MonitoringMessage message) {
            if (!message.hasSnapshot()) {
                ctx.close();
                return;
            }
            if (ctx.channel() != channel || !ctx.channel().isActive()) {
                return;
            }
            feed.receive(message.getSnapshot());
            if (!received) {
                log.info("Receiving viewer snapshots from {}", ctx.channel().remoteAddress());
                received = true;
            }
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            if (received && running) {
                log.warn("Monitoring server disconnected, resubscribing in one second");
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            log.warn("Closing monitoring connection after {}", cause.getClass().getSimpleName());
            ctx.close();
        }
    }
}
