package net.truva.truvapaper.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelOutboundHandler;
import java.util.Map;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketBundleUnpacker;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.protocol.Packet;
import net.truva.truvapaper.util.Verify;
import org.jspecify.annotations.Nullable;

/**
 * An entity that moves next to 50 players causes 50 encodings of the same packet. Here only the first one is real, the others copy its bytes.
 * If no plugin has a handler in the pipeline, the bytes also go straight to {@link FrameCoalescer} instead of through all handlers.
 */
public final class EncodeOnce {

    /** -Dtruvapaper.encodeOnce=false turns this off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.encodeOnce", "true"));
    /** -Dtruvapaper.encodeOnce.verify=true encodes every packet again and compares the bytes. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.encodeOnce.verify") ? new Verify("encode once") : null;

    private static final ThreadLocal<ByteBuf> SCRATCH = ThreadLocal.withInitial(() -> Unpooled.buffer(256));

    private final Channel channel;
    private final FrameCoalescer frames;
    private final PacketEncoder<?> encoder;
    /** Size from which packets are compressed, -1 without compression. */
    private final int threshold;

    private EncodeOnce(final Channel channel, final FrameCoalescer frames, final PacketEncoder<?> encoder, final int threshold) {
        this.channel = channel;
        this.frames = frames;
        this.encoder = encoder;
        this.threshold = threshold;
    }

    public interface Encoder {
        void encode(ByteBuf output);
    }

    /** Any thread. Two threads may encode at the same time, the result is the same. */
    public static byte[] bytes(final ReusablePacket packet, final Encoder encoder) {
        final byte[] known = packet.encoded;
        if (known != null && VERIFY == null) {
            return known;
        }
        final ByteBuf scratch = SCRATCH.get().clear();
        encoder.encode(scratch);
        final byte[] bytes = ByteBufUtil.getBytes(scratch);
        if (known != null) {
            VERIFY.check(java.util.Arrays.equals(known, bytes), packet);
        }
        packet.encoded = bytes;
        return bytes;
    }

    /** Network thread. @return null if a plugin or anything else unknown wants to see the packets on their way */
    public static @Nullable EncodeOnce direct(final Channel channel) {
        if (!ENABLED || !FrameCoalescer.ENABLED) {
            return null;
        }
        FrameCoalescer frames = null;
        PacketEncoder<?> encoder = null;
        int threshold = -1;
        for (final Map.Entry<String, ChannelHandler> entry : channel.pipeline()) {
            final ChannelHandler handler = entry.getValue();
            if (handler instanceof FrameCoalescer found) {
                frames = found;
            } else if (frames == null || !(handler instanceof ChannelOutboundHandler)) {
                continue; // handlers before the coalescer get its output as usual
            } else if (handler.getClass() == CompressionEncoder.class && encoder == null) {
                threshold = ((CompressionEncoder) handler).getThreshold();
            } else if (handler.getClass() == PacketEncoder.class && encoder == null) {
                encoder = (PacketEncoder<?>) handler;
            } else if (handler.getClass() != PacketBundleUnpacker.class && handler.getClass() != Connection.PASS_THROUGH) {
                return null;
            }
        }
        return encoder == null ? null : new EncodeOnce(channel, frames, encoder, threshold);
    }

    /** Network thread. @return null if the packets have to be written one by one */
    public PacketGroup.Part @Nullable [] parts(final PacketGroup group) {
        if (net.minecraft.util.profiling.jfr.JvmProfiler.INSTANCE.isRunning()) { // the profiler counts single packets
            return null;
        }
        return group.parts(this.threshold, packet -> this.encoder.truvapaper$bytes(packet, (ReusablePacket) packet));
    }

    /** Network thread. @return false if the packets have to take the normal way */
    public boolean write(final PacketGroup.Part part) {
        if (part.frames() == null || !this.channel.isOpen()) {
            return false;
        }
        this.frames.appendFrames(part.frames());
        return true;
    }

    /** Network thread. @return false if the packet has to take the normal way */
    public boolean write(final Packet<?> packet) {
        if (!(packet instanceof ReusablePacket reusable) || !this.channel.isOpen()) {
            return false;
        }
        final byte[] bytes = this.encoder.truvapaper$bytes(packet, reusable);
        if (this.threshold >= 0 && bytes.length >= this.threshold) {
            return false;
        }
        this.encoder.truvapaper$count(this.channel, packet, bytes.length);
        this.frames.append(bytes, this.threshold >= 0);
        return true;
    }
}
