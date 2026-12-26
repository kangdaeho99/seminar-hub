package com.seminarhub.monitoring.mobile.tcp;

import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ReconnectOnCloseListener implements ChannelFutureListener {

    private final Runnable reconnect;
    private final int reconnectDelaySeconds;

    @Override
    public void operationComplete(ChannelFuture future) {
        future.channel().eventLoop().schedule(reconnect, reconnectDelaySeconds, TimeUnit.SECONDS);
    }
}
