package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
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
            processing.execute(() -> store.recordViewerSignal(message.getViewerSignal(), Instant.now()));
        }
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext context) {
        // 이번에 읽은 신호를 모두 기록한 뒤 다음 데이터를 읽는다.
        processing.execute(context::read);
    }
}
