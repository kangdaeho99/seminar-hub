package com.seminarhub.monitoring.protocol;

import com.google.protobuf.CodedOutputStream;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.EncoderException;
import io.netty.handler.codec.MessageToMessageEncoder;
import java.io.IOException;
import java.util.List;

@ChannelHandler.Sharable
public final class MonitoringMessageEncoder extends MessageToMessageEncoder<MonitoringMessage> {

    @Override
    protected void encode(ChannelHandlerContext context, MonitoringMessage message, List<Object> out) {
        out.add(encodeFrame(context.alloc(), message));
    }

    public static ByteBuf encodeFrame(ByteBufAllocator allocator, MonitoringMessage message) {
        int length = message.getSerializedSize();
        ByteBuf frame = allocator.directBuffer(Integer.BYTES + length);
        try {
            frame.writeInt(length);
            CodedOutputStream output = CodedOutputStream.newInstance(frame.nioBuffer(frame.writerIndex(), length));
            message.writeTo(output);
            output.flush();
            // NIO 버퍼에 직접 쓴 바이트는 Netty의 writerIndex에 반영되지 않는다.
            frame.writerIndex(frame.writerIndex() + length);
            return frame;
        } catch (IOException | RuntimeException e) {
            frame.release();
            throw new EncoderException(e);
        }
    }
}
