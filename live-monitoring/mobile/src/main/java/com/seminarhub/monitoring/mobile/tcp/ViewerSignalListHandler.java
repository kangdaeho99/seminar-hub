package com.seminarhub.monitoring.mobile.tcp;

import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.Subscribe;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@ChannelHandler.Sharable
@Slf4j
public final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private static final MonitoringMessage SUBSCRIBE = MonitoringMessage.newBuilder()
        .setSubscribe(Subscribe.getDefaultInstance())
        .build();

    @Override
    public void channelActive(ChannelHandlerContext context) {
        context.writeAndFlush(SUBSCRIBE).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
        context.fireChannelActive();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        if (message.hasViewerSignalList()) {
            log.debug("Received viewer signals for {} seminars", message.getViewerSignalList().getSeminarsCount());
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
        log.warn("Monitoring connection failed", cause);
        context.close();
    }
}
