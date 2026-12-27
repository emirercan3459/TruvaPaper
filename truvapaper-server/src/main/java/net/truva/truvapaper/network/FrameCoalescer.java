package net.truva.truvapaper.network;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayDeque;
import net.minecraft.network.VarInt;
import net.truva.truvapaper.util.Verify;

/**
 * Replaces the length prepender. The original allocates one buffer per packet and hands every one of them to the socket on its own.
 * Unflushed packets cannot reach the client anyway, so here they are collected in one buffer until the flush. Bytes and order stay the same.
 */
public final class FrameCoalescer extends ChannelOutboundHandlerAdapter {

    /** -Dtruvapaper.coalesceFrames=false turns this off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.coalesceFrames", "true"));
    /** -Dtruvapaper.coalesceFrames.verify=true splits every collected buffer again and compares the packets. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.coalesceFrames.verify") ? new Verify("coalesce frames") : null;

    private static final int MIN_SIZE = 256;
    /** Hand over at this size even without a flush, so that netty still sees how much is waiting. */
    private static final int MAX_SIZE = 64 * 1024;

    private final ArrayDeque<byte[]> expected = VERIFY == null ? null : new ArrayDeque<>();
    private ByteBuf collected;
    private int nextSize = MIN_SIZE;

    @Override
    public void write(final ChannelHandlerContext ctx, final Object message, final ChannelPromise promise) {
        if (!(message instanceof ByteBuf packet)) {
            this.handOver(ctx, ctx.voidPromise());
            ctx.write(message, promise);
            return;
        }
        try {
            final int length = packet.readableBytes();
            final int header = VarInt.getByteSize(length);
            if (header > 3) {
                throw new EncoderException("Packet too large: size " + length + " is over 8");
            }
            if (this.collected == null) {
                this.collected = ctx.alloc().ioBuffer(Math.max(this.nextSize, header + length));
            }
            this.collected.ensureWritable(header + length);
            VarInt.write(this.collected, length);
            this.collected.writeBytes(packet, packet.readerIndex(), length);
            if (VERIFY != null) {
                final byte[] copy = new byte[length];
                packet.getBytes(packet.readerIndex(), copy);
                this.expected.add(copy);
            }
        } finally {
            packet.release();
        }
        // Somebody waits for this packet: its promise has to belong to a real write
        if (!promise.isVoid()) {
            this.handOver(ctx, promise);
        } else if (this.collected.readableBytes() >= MAX_SIZE) {
            this.handOver(ctx, ctx.voidPromise());
        }
    }

    private void handOver(final ChannelHandlerContext ctx, final ChannelPromise promise) {
        final ByteBuf buffer = this.collected;
        if (buffer == null) {
            return;
        }
        this.collected = null;
        this.nextSize = Math.clamp(buffer.readableBytes(), MIN_SIZE, MAX_SIZE);
        if (VERIFY != null) {
            this.verify(buffer.duplicate());
        }
        ctx.write(buffer, promise);
    }

    private void verify(final ByteBuf buffer) {
        while (buffer.isReadable()) {
            final byte[] actual = new byte[VarInt.read(buffer)];
            buffer.readBytes(actual);
            VERIFY.check(java.util.Arrays.equals(actual, this.expected.poll()), "packet bytes");
        }
        VERIFY.check(this.expected.isEmpty(), "missing packets");
        this.expected.clear();
    }

    @Override
    public void flush(final ChannelHandlerContext ctx) {
        this.handOver(ctx, ctx.voidPromise());
        ctx.flush();
    }

    @Override
    public void disconnect(final ChannelHandlerContext ctx, final ChannelPromise promise) {
        this.handOver(ctx, ctx.voidPromise());
        ctx.disconnect(promise);
    }

    @Override
    public void close(final ChannelHandlerContext ctx, final ChannelPromise promise) {
        this.handOver(ctx, ctx.voidPromise());
        ctx.close(promise);
    }

    @Override
    public void handlerRemoved(final ChannelHandlerContext ctx) {
        this.handOver(ctx, ctx.voidPromise());
    }
}
