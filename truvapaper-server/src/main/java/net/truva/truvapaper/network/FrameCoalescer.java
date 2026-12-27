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
    /** Belong to the packets in {@link #collected} and are completed when it was written. */
    private final java.util.ArrayList<ChannelPromise> waiting = new java.util.ArrayList<>();
    private ByteBuf collected;
    private int nextSize = MIN_SIZE;

    private ChannelHandlerContext context;

    @Override
    public void handlerAdded(final ChannelHandlerContext ctx) {
        this.context = ctx;
    }

    /** Network thread: packets that are already encoded, with their lengths. */
    void appendFrames(final byte[] frames) {
        if (this.collected == null) {
            this.collected = this.context.alloc().ioBuffer(Math.max(this.nextSize, frames.length));
        }
        this.collected.writeBytes(frames);
        if (VERIFY != null) {
            final ByteBuf buffer = io.netty.buffer.Unpooled.wrappedBuffer(frames);
            while (buffer.isReadable()) {
                final byte[] copy = new byte[VarInt.read(buffer)];
                buffer.readBytes(copy);
                this.expected.add(copy);
            }
        }
        if (this.collected.readableBytes() >= MAX_SIZE) {
            this.handOver(this.context);
        }
    }

    /** Network thread: a packet that is already encoded. With compression, a zero means that the packet is too small for it. */
    void append(final byte[] packet, final boolean compression) {
        final int length = packet.length + (compression ? 1 : 0);
        final int header = VarInt.getByteSize(length);
        if (this.collected == null) {
            this.collected = this.context.alloc().ioBuffer(Math.max(this.nextSize, header + length));
        }
        this.collected.ensureWritable(header + length);
        VarInt.write(this.collected, length);
        if (compression) {
            this.collected.writeByte(0);
        }
        this.collected.writeBytes(packet);
        if (VERIFY != null) {
            final byte[] copy = new byte[length];
            System.arraycopy(packet, 0, copy, length - packet.length, packet.length);
            this.expected.add(copy);
        }
        if (this.collected.readableBytes() >= MAX_SIZE) {
            this.handOver(this.context);
        }
    }

    @Override
    public void write(final ChannelHandlerContext ctx, final Object message, final ChannelPromise promise) {
        if (!(message instanceof ByteBuf packet)) {
            this.handOver(ctx);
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
        // Somebody may wait for this packet. Plugins like PacketEvents cause such a promise for every single one.
        if (!promise.isVoid()) {
            this.waiting.add(promise);
        }
        if (this.collected.readableBytes() >= MAX_SIZE) {
            this.handOver(ctx);
        }
    }

    private void handOver(final ChannelHandlerContext ctx) {
        final ByteBuf buffer = this.collected;
        if (buffer == null) {
            return;
        }
        this.collected = null;
        this.nextSize = Math.clamp(buffer.readableBytes(), MIN_SIZE, MAX_SIZE);
        if (VERIFY != null) {
            this.verify(buffer.duplicate());
        }
        if (this.waiting.isEmpty()) {
            ctx.write(buffer, ctx.voidPromise());
            return;
        }
        final ChannelPromise[] promises = this.waiting.toArray(new ChannelPromise[0]);
        this.waiting.clear();
        ctx.write(buffer).addListener(result -> {
            for (final ChannelPromise promise : promises) {
                if (result.isSuccess()) {
                    promise.trySuccess();
                } else {
                    promise.tryFailure(result.cause());
                }
            }
        });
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
        this.handOver(ctx);
        ctx.flush();
    }

    @Override
    public void disconnect(final ChannelHandlerContext ctx, final ChannelPromise promise) {
        this.handOver(ctx);
        ctx.disconnect(promise);
    }

    @Override
    public void close(final ChannelHandlerContext ctx, final ChannelPromise promise) {
        this.handOver(ctx);
        ctx.close(promise);
    }

    @Override
    public void handlerRemoved(final ChannelHandlerContext ctx) {
        this.handOver(ctx);
    }
}
