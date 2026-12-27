package net.truva.truvapaper.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.VarInt;
import net.minecraft.network.protocol.Packet;
import org.jspecify.annotations.Nullable;

/** The packets of one entity in one tick. All its viewers share this object, and also the bytes of all packets together. */
public final class PacketGroup {

    /** Final fields, so that other network threads may see it without a lock. */
    private record Frames(int threshold, byte @Nullable [] bytes) {}

    public final Packet<?>[] packets;
    private Frames frames;

    PacketGroup(final Packet<?>[] packets) {
        this.packets = packets;
    }

    /** @return all packets with their lengths, or null if one of them needs the normal way */
    byte @Nullable [] frames(final int threshold, final java.util.function.Function<Packet<?>, byte[]> encoder) {
        final Frames known = this.frames;
        if (known != null && known.threshold == threshold && EncodeOnce.VERIFY == null) {
            return known.bytes;
        }
        final byte[] bytes = this.build(threshold, encoder);
        if (known != null && known.threshold == threshold) {
            EncodeOnce.VERIFY.check(java.util.Arrays.equals(known.bytes, bytes), "group");
        }
        this.frames = new Frames(threshold, bytes);
        return bytes;
    }

    private byte @Nullable [] build(final int threshold, final java.util.function.Function<Packet<?>, byte[]> encoder) {
        final ByteBuf buffer = Unpooled.buffer(64);
        for (final Packet<?> packet : this.packets) {
            if (!(packet instanceof ReusablePacket)) {
                return null;
            }
            final byte[] bytes = encoder.apply(packet);
            if (threshold >= 0 && bytes.length >= threshold) {
                return null;
            }
            VarInt.write(buffer, bytes.length + (threshold >= 0 ? 1 : 0));
            if (threshold >= 0) {
                buffer.writeByte(0);
            }
            buffer.writeBytes(bytes);
        }
        return ByteBufUtil.getBytes(buffer);
    }
}
