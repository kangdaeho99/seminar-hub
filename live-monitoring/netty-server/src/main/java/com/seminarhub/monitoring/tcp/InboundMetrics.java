package com.seminarhub.monitoring.tcp;

import com.seminarhub.monitoring.MonitoringMode;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.util.concurrent.atomic.LongAdder;

/** Count complete messages, not arbitrary socket reads. */
@ChannelHandler.Sharable
public final class InboundMetrics extends ChannelInboundHandlerAdapter {

    public record Counts(long connections, long frames, long signals, long updates, long errors) {}

    private final MonitoringMode mode;
    private final LongAdder connections = new LongAdder();
    private final LongAdder frames = new LongAdder();
    private final LongAdder signals = new LongAdder();
    private final LongAdder updates = new LongAdder();
    private final LongAdder errors = new LongAdder();

    public InboundMetrics(MonitoringMode mode) {
        this.mode = mode;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        connections.increment();
        ctx.fireChannelActive();
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        connections.decrement();
        ctx.fireChannelInactive();
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) {
        ByteBuf frame = (ByteBuf) message;
        if (!ctx.channel().isActive() || !frame.isReadable()) {
            frame.release();
            reject(ctx);
            return;
        }
        frames.increment();
        if (mode == MonitoringMode.FRAME) {
            frame.release();
            return;
        }
        ctx.fireChannelRead(frame);
    }

    void signalDecoded() {
        signals.increment();
    }

    void stateUpdated() {
        updates.increment();
    }

    void reject(ChannelHandlerContext ctx) {
        if (ctx.channel().isActive()) {
            errors.increment();
            ctx.close();
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        reject(ctx);
    }

    public Counts counts() {
        return new Counts(connections.sum(), frames.sum(), signals.sum(), updates.sum(), errors.sum());
    }
}
