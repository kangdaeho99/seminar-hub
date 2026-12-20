package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.MonitoringMode;
import com.seminarhub.monitoring.model.ViewerRegistry;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.group.ChannelGroup;
import java.time.Instant;

@ChannelHandler.Sharable
final class MonitoringRequestHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private final MonitoringMode mode;
    private final InboundMetrics metrics;
    private final ViewerRegistry registry;
    private final ChannelGroup subscribers;

    MonitoringRequestHandler(MonitoringMode mode, InboundMetrics metrics,
                             ViewerRegistry registry, ChannelGroup subscribers) {
        this.mode = mode;
        this.metrics = metrics;
        this.registry = registry;
        this.subscribers = subscribers;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, MonitoringMessage message) {
        if (message.hasSubscribe() && mode == MonitoringMode.TRACK) {
            subscribers.add(ctx.channel());
            return;
        }
        ViewerSignal signal = message.getSignal();
        if (!message.hasSignal() || signal.getSeminarId() <= 0 || signal.getMemberId() <= 0) {
            metrics.reject(ctx);
            return;
        }
        metrics.signalDecoded();
        if (mode == MonitoringMode.TRACK) {
            registry.report(signal.getSeminarId(), signal.getMemberId(), Instant.now());
            metrics.stateUpdated();
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        metrics.reject(ctx);
    }
}
