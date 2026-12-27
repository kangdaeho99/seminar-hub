package com.seminarhub.monitoring.mobile.tcp;

import com.seminarhub.domain.seminar.repository.SeminarRepository;
import com.seminarhub.monitoring.mobile.sse.ViewerSignalSseService;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import com.seminarhub.monitoring.protocol.SeminarViewers;
import com.seminarhub.monitoring.protocol.Subscribe;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.util.AttributeKey;
import io.netty.util.concurrent.EventExecutorGroup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@ChannelHandler.Sharable
@RequiredArgsConstructor
@Slf4j
public final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    static final AttributeKey<EventExecutorGroup> PROCESSING =
        AttributeKey.valueOf(ViewerSignalListHandler.class, "processing");

    private static final MonitoringMessage SUBSCRIBE = MonitoringMessage.newBuilder()
        .setSubscribe(Subscribe.getDefaultInstance())
        .build();

    private final SeminarRepository seminarRepository;
    private final ViewerSignalSseService viewerSignalSseService;

    @Override
    public void channelActive(ChannelHandlerContext context) {
        context.writeAndFlush(SUBSCRIBE).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        EventExecutorGroup processing = context.channel().attr(PROCESSING).get();
        processing.execute(new Runnable() {
            @Override
            public void run() {
                for (SeminarViewers seminar : message.getViewerSignalList().getSeminarsList()) {
                    long seminarId = seminar.getSeminarId();
                    if (viewerSignalSseService.hasSubscribers(seminarId)
                        && seminarRepository.existsByIdAndMonitoringEventEligibleTrueAndDeletedAtIsNull(seminarId)) {
                        viewerSignalSseService.send(seminar);
                    }
                }
            }
        });
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
        log.warn("Monitoring connection failed", cause);
        context.close();
    }
}
