package com.seminarhub.monitoring.mobile.tcp.handler;

import com.seminarhub.monitoring.mobile.model.ViewerCountStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@ChannelHandler.Sharable
@RequiredArgsConstructor
public final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private final ViewerCountStore store;

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        if (message.hasViewerSignalList()) {
            store.replaceViewerCounts(message.getViewerSignalList());
        }
    }
}
