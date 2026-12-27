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
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.EventExecutorGroup;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@ChannelHandler.Sharable
@RequiredArgsConstructor
@Slf4j
public final class ViewerSignalListHandler extends SimpleChannelInboundHandler<MonitoringMessage> {

    private static final MonitoringMessage SUBSCRIBE = MonitoringMessage.newBuilder()
        .setSubscribe(Subscribe.getDefaultInstance())
        .build();

    private final SeminarRepository seminarRepository;
    private final ViewerSignalSseService viewerSignalSseService;
    private final EventExecutorGroup processing = new DefaultEventExecutorGroup(1);

    @Override
    public void channelActive(ChannelHandlerContext context) {
        context.writeAndFlush(SUBSCRIBE).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, MonitoringMessage message) {
        processing.execute(new Runnable() {
            @Override
            public void run() {
                List<SeminarViewers> seminars = message.getViewerSignalList().getSeminarsList();
                List<Long> seminarIds = new ArrayList<>(seminars.size());
                for (SeminarViewers seminar : seminars) {
                    seminarIds.add(seminar.getSeminarId());
                }

                Set<Long> eligibleIds = seminarRepository.findMonitoringEligibleIds(seminarIds);
                for (SeminarViewers seminar : seminars) {
                    long seminarId = seminar.getSeminarId();
                    if (!eligibleIds.contains(seminarId)) {
                        continue;
                    }

                    for (long memberId : seminar.getMemberIdsList()) {
                        viewerSignalSseService.send(seminarId, memberId);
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

    @PreDestroy
    void shutdown() {
        processing.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }
}
