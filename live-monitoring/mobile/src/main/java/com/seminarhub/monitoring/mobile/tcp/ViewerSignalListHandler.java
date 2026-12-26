package com.seminarhub.monitoring.mobile.tcp;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@ChannelHandler.Sharable
@Slf4j
public final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        if (message.hasViewerSignalList()) {
            log.debug("Received viewer signals for {} seminars", message.getViewerSignalList().getSeminarsCount());
        }
    }
}
