package protokol;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.bukkit.plugin.java.JavaPlugin;

/** ProtocolLib kullanan tipik eklenti: her paketi sayar, hareketi okur, bas cevirmeyi degistirir veya iptal eder. */
public final class ProtokolTest extends JavaPlugin {
    private final LongAdder read = new LongAdder(), changed = new LongAdder(), cancelled = new LongAdder(), received = new LongAdder(), bad = new LongAdder();
    private final Map<String, LongAdder> types = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        final List<PacketType> all = StreamSupport.stream(PacketType.values().spliterator(), false)
            .filter(type -> type.getProtocol() == PacketType.Protocol.PLAY && type.isSupported()).collect(Collectors.toList());
        ProtocolLibrary.getProtocolManager().addPacketListener(new PacketAdapter(this, ListenerPriority.NORMAL, all) {
            @Override
            public void onPacketSending(final PacketEvent event) {
                final PacketType type = event.getPacketType();
                ProtokolTest.this.types.computeIfAbsent(type.name(), k -> new LongAdder()).increment();
                if (type == PacketType.Play.Server.REL_ENTITY_MOVE) {
                    if (event.getPacket().getIntegers().read(0) <= 0) ProtokolTest.this.bad.increment();
                    ProtokolTest.this.read.increment();
                } else if (type == PacketType.Play.Server.ENTITY_HEAD_ROTATION) {
                    if (event.getPlayer().getEntityId() % 2 == 0) { event.setCancelled(true); ProtokolTest.this.cancelled.increment(); return; }
                    final var copy = event.getPacket().deepClone(); // ayni paket nesnesi baska oyunculara da gider
                    copy.getBytes().write(0, (byte) 64);
                    event.setPacket(copy);
                    ProtokolTest.this.changed.increment();
                }
            }

            @Override
            public void onPacketReceiving(final PacketEvent event) { ProtokolTest.this.received.increment(); }
        });
    }

    @Override
    public void onDisable() {
        final long sent = this.types.values().stream().mapToLong(LongAdder::sum).sum();
        System.out.println("PAKET TESTI: giden " + sent + ", okunan " + this.read + ", degisen " + this.changed + ", iptal " + this.cancelled + ", gelen " + this.received + ", bozuk " + this.bad
            + ", bota ulasmasi gereken " + (sent - this.cancelled.sum()));
        this.types.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(12).forEach(e -> System.out.println("PAKET TURU " + e.getKey() + " " + e.getValue()));
    }
}
