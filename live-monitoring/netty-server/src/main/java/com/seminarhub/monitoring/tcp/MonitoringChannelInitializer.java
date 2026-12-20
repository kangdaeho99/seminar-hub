package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.model.ViewerSignalStore;
import com.seminarhub.monitoring.protocol.MonitoringMessage;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.group.ChannelGroup;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.protobuf.ProtobufDecoder;
import io.netty.handler.codec.protobuf.ProtobufEncoder;
import io.netty.util.concurrent.EventExecutorGroup;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class MonitoringChannelInitializer extends ChannelInitializer<Channel> {

    private final ChannelGroup channelGroupAll;
    private final ChannelGroup channelGroupSubscribers;
    private final EventExecutorGroup eventExecutorGroupProcessing;
    private final ViewerSignalStore viewerSignalStore;
    private final ProtobufDecoder protobufDecoder = new ProtobufDecoder(MonitoringMessage.getDefaultInstance());
    private final LengthFieldPrepender lengthFieldPrepender = new LengthFieldPrepender(Integer.BYTES);
    private final ProtobufEncoder protobufEncoder = new ProtobufEncoder();

    @Override
    protected void initChannel(Channel channelClient) {
        channelGroupAll.add(channelClient);
        channelClient.pipeline().addLast(
            new LengthFieldBasedFrameDecoder(4096 + Integer.BYTES, 0, Integer.BYTES, 0, Integer.BYTES),
            protobufDecoder, lengthFieldPrepender, protobufEncoder,
            new ViewerSignalHandler(viewerSignalStore, channelGroupSubscribers, eventExecutorGroupProcessing));
    }
}
