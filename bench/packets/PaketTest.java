package paket;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import java.util.concurrent.atomic.LongAdder;
import org.bukkit.plugin.java.JavaPlugin;

/** PacketEvents kullanan tipik eklenti: her paketi gorur, birini okur, birini degistirir, birini iptal eder. */
public final class PaketTest extends JavaPlugin {
    private final LongAdder sent = new LongAdder(), read = new LongAdder(), changed = new LongAdder(), cancelled = new LongAdder(), received = new LongAdder(), bad = new LongAdder();

    private final java.util.Map<String, LongAdder> types = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        PacketEvents.getAPI().getEventManager().registerListener(new PacketListenerAbstract(PacketListenerPriority.NORMAL) {
            @Override
            public void onPacketSend(final PacketSendEvent event) {
                PaketTest.this.sent.increment();
                PaketTest.this.types.computeIfAbsent(event.getPacketType().getName(), k -> new LongAdder()).increment();
                if (event.getPacketType() == PacketType.Play.Server.ENTITY_RELATIVE_MOVE) {
                    final WrapperPlayServerEntityRelativeMove move = new WrapperPlayServerEntityRelativeMove(event);
                    if (move.getEntityId() <= 0 || Math.abs(move.getDeltaX()) > 8) PaketTest.this.bad.increment();
                    PaketTest.this.read.increment();
                } else if (event.getPacketType() == PacketType.Play.Server.ENTITY_HEAD_LOOK) {
                    if (event.getUser().getEntityId() % 2 == 0) { event.setCancelled(true); PaketTest.this.cancelled.increment(); return; }
                    new WrapperPlayServerEntityHeadLook(event).setHeadYaw(90);
                    event.markForReEncode(true);
                    PaketTest.this.changed.increment();
                }
            }

            @Override
            public void onPacketReceive(final PacketReceiveEvent event) { PaketTest.this.received.increment(); }
        });
    }

    @Override
    public void onDisable() {
        System.out.println("PAKET TESTI: giden " + this.sent + ", okunan " + this.read + ", degisen " + this.changed + ", iptal " + this.cancelled + ", gelen " + this.received + ", bozuk " + this.bad
            + ", bota ulasmasi gereken " + (this.sent.sum() - this.cancelled.sum()));
        this.types.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().sum(), a.getValue().sum())).limit(9).forEach(e -> System.out.println("PAKET TURU " + e.getKey() + " " + e.getValue()));
    }
}
