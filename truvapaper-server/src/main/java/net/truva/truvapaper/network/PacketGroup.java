package net.truva.truvapaper.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.VarInt;
import net.minecraft.network.protocol.Packet;

/** Packets in a row that go to the same viewers. All of them share this object, and also the bytes of the packets. */
public final class PacketGroup {

    /** Packets that follow each other: their frames with lengths, or one packet without bytes that needs the normal way. */
    public record Part(byte[] frames, Packet<?>[] packets) {}

    /** Final fields, so that other network threads may see it without a lock. */
    private record Parts(int threshold, Part[] list) {}

    public final Packet<?>[] packets;
    private Parts parts;

    PacketGroup(final Packet<?>[] packets) {
        this.packets = packets;
    }

    Part[] parts(final int threshold, final Function<Packet<?>, byte[]> encoder) {
        final Parts known = this.parts;
        if (known != null && known.threshold == threshold && EncodeOnce.VERIFY == null) {
            return known.list;
        }
        final Part[] list = this.build(threshold, encoder);
        if (known != null && known.threshold == threshold) {
            boolean same = known.list.length == list.length;
            for (int i = 0; same && i < list.length; ++i) {
                same = java.util.Arrays.equals(known.list[i].frames, list[i].frames) && java.util.Arrays.equals(known.list[i].packets, list[i].packets);
            }
            EncodeOnce.VERIFY.check(same, "group");
        }
        this.parts = new Parts(threshold, list);
        return list;
    }

    private Part[] build(final int threshold, final Function<Packet<?>, byte[]> encoder) {
        final List<Part> list = new ArrayList<>();
        final ByteBuf buffer = Unpooled.buffer(this.packets.length * 16);
        int first = 0;
        for (int i = 0; i < this.packets.length; ++i) {
            final Packet<?> packet = this.packets[i];
            final byte[] bytes = packet instanceof ReusablePacket ? encoder.apply(packet) : null;
            if (bytes == null || threshold >= 0 && bytes.length >= threshold) {
                this.finish(list, buffer, first, i);
                list.add(new Part(null, new Packet<?>[]{packet}));
                first = i + 1;
                continue;
            }
            VarInt.write(buffer, bytes.length + (threshold >= 0 ? 1 : 0));
            if (threshold >= 0) {
                buffer.writeByte(0);
            }
            buffer.writeBytes(bytes);
        }
        this.finish(list, buffer, first, this.packets.length);
        return list.toArray(new Part[0]);
    }

    private void finish(final List<Part> list, final ByteBuf buffer, final int from, final int to) {
        if (from < to) {
            list.add(new Part(ByteBufUtil.getBytes(buffer), java.util.Arrays.copyOfRange(this.packets, from, to)));
            buffer.clear();
        }
    }
}
