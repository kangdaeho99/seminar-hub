package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.MonitoringMode;
import com.seminarhub.monitoring.model.ViewerRegistry;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.group.ChannelGroup;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import io.netty.handler.codec.protobuf.ProtobufEncoder;

public final class MonitoringChannelInitializer extends ChannelInitializer<Channel> {

    private static final int MAX_PAYLOAD_BYTES = 16 * 1024;

    private final MonitoringMode mode;
    private final InboundMetrics metrics;
    private final MonitoringRequestHandler requestHandler;

    public MonitoringChannelInitializer(MonitoringMode mode, InboundMetrics metrics,
                                        ViewerRegistry registry, ChannelGroup subscribers) {
        this.mode = mode;
        this.metrics = metrics;
        requestHandler = new MonitoringRequestHandler(mode, metrics, registry, subscribers);
    }

    @Override
    protected void initChannel(Channel channel) {
        var pipeline = channel.pipeline()
            .addLast(new LengthFieldBasedFrameDecoder(
                MAX_PAYLOAD_BYTES + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES, true))
            .addLast(metrics);
        if (mode == MonitoringMode.FRAME) {
            return;
        }
        pipeline.addLast(new ProtobufDecoder(MonitoringMessage.getDefaultInstance()));
        if (mode == MonitoringMode.TRACK) {
            pipeline.addLast(new LengthFieldPrepender(Integer.BYTES))
                .addLast(new ProtobufEncoder());
        }
        pipeline.addLast(requestHandler);
    }
}
