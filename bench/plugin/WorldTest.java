package bench;

import io.papermc.paper.event.entity.EntityMoveEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Bagimsiz dunya testi: dunya basina TPS, eklenti kodu ayni anda iki thread'de mi, sandiklar arasi tasimada esya kaybi/cogalmasi var mi. */
final class WorldTest implements Listener {
    private static final int SECONDS = 25, ITEMS = 64;
    private final JavaPlugin plugin;
    private final List<World> worlds = new ArrayList<>();
    private final AtomicInteger errors = new AtomicInteger();
    private final AtomicLong events = new AtomicLong(), moves = new AtomicLong(), foreign = new AtomicLong();
    private volatile Thread inside;
    private int depth;
    /** 0: eklenti yavas dunyaya hic dokunmaz, yalnizca mesaj yollar */
    private final int perTick = Integer.getInteger("bench.worlds.moves", 5);
    private volatile boolean running;
    private volatile long worstTask;

    WorldTest(final JavaPlugin plugin) { this.plugin = plugin; }

    void start() { Bukkit.getScheduler().runTaskLater(this.plugin, this::prepare, 240); }

    private void prepare() {
        this.worlds.addAll(Bukkit.getWorlds());
        for (final World world : this.worlds) {
            world.addPluginChunkTicket(0, 0, this.plugin);
            final Block block = world.getBlockAt(4, 100, 4);
            block.setType(Material.CHEST);
            this.chest(world).setItem(0, new ItemStack(Material.DIAMOND, ITEMS));
        }
        Bukkit.getPluginManager().registerEvents(this, this.plugin);
        this.running = true;
        final Map<World, Long> before = new HashMap<>();
        this.worlds.forEach(w -> before.put(w, w.getGameTime()));
        final int tick = Bukkit.getCurrentTick();
        final long start = System.nanoTime();
        Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
            if (!this.running) return;
            final long t = System.nanoTime();
            this.enter();
            for (int i = 0; i < this.perTick; i++) this.move();
            if (this.perTick > 0) this.players(); else for (final Player player : Bukkit.getOnlinePlayers()) player.sendMessage("duyuru");
            this.leave();
            this.worstTask = Math.max(this.worstTask, System.nanoTime() - t);
            if (System.nanoTime() - start > SECONDS * 1_000_000_000L) this.finish(before, tick, (System.nanoTime() - start) / 1e9);
        }, 1, 1);
    }

    private Inventory chest(final World world) { return ((Chest) world.getBlockAt(4, 100, 4).getState(false)).getInventory(); }

    /** Bilerek korumasiz oku-degistir-yaz */
    private void move() {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final World from = this.worlds.get(random.nextInt(this.worlds.size())), to = this.worlds.get(random.nextInt(this.worlds.size()));
        if (from == to) return;
        final Inventory a = this.chest(from), b = this.chest(to);
        if (!a.contains(Material.DIAMOND)) return;
        if (!a.removeItem(new ItemStack(Material.DIAMOND)).isEmpty()) return;
        if (!b.addItem(new ItemStack(Material.DIAMOND)).isEmpty()) this.fail("sandik dolu");
        this.moves.incrementAndGet();
    }

    /** Elde tutulan oyuncu nesneleri: envanter ile sandik arasi tasima, can, konum */
    private void players() {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        for (final Player player : Bukkit.getOnlinePlayers()) {
            if (random.nextInt(10) != 0) continue;
            final Inventory chest = this.chest(this.worlds.get(random.nextInt(this.worlds.size()))), own = player.getInventory();
            final Inventory from = random.nextBoolean() ? chest : own, to = from == chest ? own : chest;
            if (from.contains(Material.DIAMOND) && from.removeItem(new ItemStack(Material.DIAMOND)).isEmpty()) {
                if (!to.addItem(new ItemStack(Material.DIAMOND)).isEmpty()) this.fail("envanter dolu");
                this.moves.incrementAndGet();
            }
            player.setHealth(1 + random.nextInt(19));
            player.setVelocity(player.getVelocity().setY(0.1));
        }
    }

    private void enter() {
        final Thread me = Thread.currentThread();
        if (this.inside != null && this.inside != me) this.fail("ayni anda iki eklenti thread'i: " + this.inside.getName() + " ve " + me.getName());
        this.inside = me; this.depth++;
    }
    private void leave() { if (--this.depth == 0) this.inside = null; }
    private void fail(final String text) { if (this.errors.incrementAndGet() < 5) this.plugin.getLogger().severe("HATA " + text); }

    @EventHandler
    public void onMove(final EntityMoveEvent event) {
        if (!this.running) return;
        this.enter();
        this.events.incrementAndGet();
        if (!Thread.currentThread().getName().equals("Server thread")) this.foreign.incrementAndGet();
        if (this.perTick > 0 && ThreadLocalRandom.current().nextInt(500) == 0) this.move();
        this.leave();
    }

    private void finish(final Map<World, Long> before, final int tick, final double seconds) {
        this.running = false;
        int sum = 0;
        final StringBuilder tps = new StringBuilder();
        for (final World world : this.worlds) {
            for (final ItemStack item : this.chest(world)) if (item != null) sum += item.getAmount();
            tps.append(String.format(java.util.Locale.ROOT, " %s=%.1f(%d oyuncu)", world.getName().replaceAll(".*[_/:]", ""), (world.getGameTime() - before.get(world)) / seconds, world.getPlayers().size()));
        }
        for (final Player player : Bukkit.getOnlinePlayers()) for (final ItemStack item : player.getInventory().getContents()) if (item != null && item.getType() == Material.DIAMOND) sum += item.getAmount();
        final int want = this.worlds.size() * ITEMS;
        final boolean ok = sum == want && this.errors.get() == 0;
        this.plugin.getLogger().info(String.format(java.util.Locale.ROOT, "DUNYA TESTI %s: esya %d/%d, hata %d, tasima %d, olay %d (dunya thread'inden %d), ana thread %.1f TPS, en uzun gorev %.0f ms", ok ? "TAMAM" : "BASARISIZ",
            sum, want, this.errors.get(), this.moves.get(), this.events.get(), this.foreign.get(), (Bukkit.getCurrentTick() - tick) / seconds, this.worstTask / 1e6));
        this.plugin.getLogger().info("DUNYA TPS:" + tps);
    }
}
