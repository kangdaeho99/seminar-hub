package com.seminarhub.monitoring.protocol;

import com.google.protobuf.CodedOutputStream;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import java.io.IOException;

@ChannelHandler.Sharable
public final class MonitoringMessageEncoder extends MessageToByteEncoder<MonitoringMessage> {

    @Override
    protected ByteBuf allocateBuffer(ChannelHandlerContext context, MonitoringMessage message, boolean preferDirect) {
        return context.alloc().directBuffer(Integer.BYTES + message.getSerializedSize());
    }

    @Override
    protected void encode(ChannelHandlerContext context, MonitoringMessage message, ByteBuf out) throws IOException {
        int length = message.getSerializedSize();
        out.writeInt(length);
        CodedOutputStream output = CodedOutputStream.newInstance(out.nioBuffer(out.writerIndex(), length));
        message.writeTo(output);
        output.flush();
        // NIO 버퍼에 직접 쓴 바이트는 Netty의 writerIndex에 반영되지 않는다.
        out.writerIndex(out.writerIndex() + length);
    }
}
