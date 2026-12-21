package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.EventLoop;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.group.ChannelGroup;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class ViewerSignalHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private final ViewerSignalStore store;
    private final ChannelGroup subscribers;
    private final EventLoop processing;

    @Override
    public void channelActive(ChannelHandlerContext context) {
        context.read();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        if (message.hasSubscribe()) {
            subscribers.add(context.channel());
        } else if (message.hasViewerSignal()) {
            Runnable recordSignal = new Runnable() {
                @Override
                public void run() {
                    ViewerSignal signal = message.getViewerSignal();
                    Instant now = Instant.now();
                    store.recordViewerSignal(signal, now);
                }
            };
            processing.execute(recordSignal);
        }
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext context) {
        Runnable requestNextRead = new Runnable() {
            @Override
            public void run() {
                context.read();
            }
        };
        processing.execute(requestNextRead);
    }
}
