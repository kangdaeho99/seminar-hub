package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.ViewerSignal;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.group.ChannelGroup;
import io.netty.util.concurrent.EventExecutorGroup;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ViewerSignalHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private final ViewerSignalStore viewerSignalStore;
    private final ChannelGroup channelGroupSubscribers;
    private final EventExecutorGroup eventExecutorGroupProcessing;

    @Override
    public void channelActive(ChannelHandlerContext channelHandlerContext) {
        channelHandlerContext.read();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext channelHandlerContext, MonitoringMessage monitoringMessage) {
        if (monitoringMessage.hasSubscribe()) {
            channelGroupSubscribers.add(channelHandlerContext.channel());
        } else if (monitoringMessage.hasViewerSignal()) {
            ViewerSignal viewerSignal = monitoringMessage.getViewerSignal();
            eventExecutorGroupProcessing.execute(
                () -> viewerSignalStore.recordViewerSignal(viewerSignal, Instant.now()));
        }
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext channelHandlerContext) {
        // 이번에 읽은 신호를 모두 기록한 뒤 다음 데이터를 읽는다.
        eventExecutorGroupProcessing.execute(channelHandlerContext::read);
    }
}
