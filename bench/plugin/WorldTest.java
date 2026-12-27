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
    private static final int SECONDS = Integer.getInteger("bench.worlds.seconds", 25), ITEMS = 64;
    private final JavaPlugin plugin;
    private final List<World> worlds = new ArrayList<>();
    private final AtomicInteger errors = new AtomicInteger();
    private final AtomicLong events = new AtomicLong(), moves = new AtomicLong(), foreign = new AtomicLong();
    private static final boolean TRAVEL = Boolean.getBoolean("bench.worlds.travel");
    private final AtomicLong trips = new AtomicLong(), respawns = new AtomicLong(), loads = new AtomicLong(), chunks = new AtomicLong();
    private volatile Thread inside;
    private int depth;
    /** 0: eklenti yavas dunyaya hic dokunmaz, yalnizca mesaj yollar */
    private final int perTick = Integer.getInteger("bench.worlds.moves", 5);
    private volatile boolean running;
    private volatile long worstTask;

    WorldTest(final JavaPlugin plugin) { this.plugin = plugin; }

    void start() { Bukkit.getScheduler().runTaskLater(this.plugin, this::prepare, Integer.getInteger("bench.worlds.delay", 240)); }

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
            if (TRAVEL && Bukkit.getCurrentTick() % 60 == 0) this.temporary();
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
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        if (this.perTick > 0 && random.nextInt(500) == 0) this.move();
        if (TRAVEL && random.nextInt(150) == 0) this.travel(event.getEntity().getWorld());
        this.leave();
    }

    /** Dunya olayi icinden oyuncuyu baska dunyaya yollar, oldurup dogurur veya baska dunyada chunk yukler */
    private void travel(final World here) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final World there = this.worlds.get(random.nextInt(this.worlds.size()));
        if (random.nextInt(3) == 0) {
            there.getChunkAt(random.nextInt(40, 60), random.nextInt(40, 60));
            this.loads.incrementAndGet();
            return;
        }
        // Once kendi dunyasindakiler: olaydan sonra bu thread o oyuncuyu islemeye devam eder
        final List<Player> players = here.getPlayers().isEmpty() ? new ArrayList<>(Bukkit.getOnlinePlayers()) : here.getPlayers();
        if (players.isEmpty()) return;
        final Player player = players.get(random.nextInt(players.size()));
        if (random.nextInt(4) == 0) {
            player.setHealth(0);
            player.spigot().respawn();
            if (player.isDead()) this.fail("dogmadi"); else this.respawns.incrementAndGet();
        } else if (there != player.getWorld()) {
            if (!player.teleport(new org.bukkit.Location(there, 8.5, 101, 8.5)) || player.getWorld() != there || !there.getPlayers().contains(player)) this.fail("isinlanmadi: " + player.getName());
            else this.trips.incrementAndGet();
        }
    }

    @EventHandler
    public void onDeath(final org.bukkit.event.entity.PlayerDeathEvent event) { event.setKeepInventory(true); event.getDrops().clear(); }

    @EventHandler
    public void onChunk(final org.bukkit.event.world.ChunkLoadEvent event) { this.chunk(); }

    @EventHandler
    public void onChunk(final org.bukkit.event.world.ChunkUnloadEvent event) { this.chunk(); }

    /** Calisirken dunya acar, oyuncu ve esya sokar, geri cikarir ve dunyayi siler */
    private World temporary;
    private int created;
    private void temporary() {
        if (this.temporary == null) {
            this.temporary = new org.bukkit.WorldCreator("gecici_" + this.created++).type(org.bukkit.WorldType.FLAT).generateStructures(false).createWorld();
            if (this.temporary == null) { this.fail("dunya acilmadi"); return; }
            for (int i = 0; i < 20; i++) this.temporary.spawn(new org.bukkit.Location(this.temporary, i % 5, -60, i / 5), org.bukkit.entity.Cow.class);
            final Player guest = Bukkit.getOnlinePlayers().iterator().next();
            if (!guest.teleport(new org.bukkit.Location(this.temporary, 8.5, -60, 8.5)) || guest.getWorld() != this.temporary) this.fail("gecici dunyaya giremedi");
            return;
        }
        for (final Player player : this.temporary.getPlayers()) if (!player.teleport(new org.bukkit.Location(this.worlds.get(0), 8.5, 101, 8.5))) this.fail("gecici dunyadan cikamadi");
        if (!Bukkit.unloadWorld(this.temporary, false) || Bukkit.getWorld(this.temporary.getName()) != null) this.fail("dunya silinmedi");
        this.temporary = null;
        this.unloaded++;
    }
    private int unloaded;

    private void chunk() {
        if (!this.running || !TRAVEL) return;
        this.enter();
        this.chunks.incrementAndGet();
        this.move();
        this.leave();
    }

    private void finish(final Map<World, Long> before, final int tick, final double seconds) {
        this.running = false;
        if (this.temporary != null) this.temporary();
        int sum = 0;
        final StringBuilder tps = new StringBuilder();
        for (final World world : this.worlds) {
            for (final ItemStack item : this.chest(world)) if (item != null) sum += item.getAmount();
            tps.append(String.format(java.util.Locale.ROOT, " %s=%.1f(%d oyuncu)", world.getName().replaceAll(".*[_/:]", ""), (world.getGameTime() - before.get(world)) / seconds, world.getPlayers().size()));
        }
        for (final Player player : Bukkit.getOnlinePlayers()) for (final ItemStack item : player.getInventory().getContents()) if (item != null && item.getType() == Material.DIAMOND) sum += item.getAmount();
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final long in = this.worlds.stream().filter(w -> w.getPlayers().contains(player)).count();
            if (in != 1 || !player.isValid()) this.fail(player.getName() + " " + in + " dunyada, gecerli=" + player.isValid());
        }
        if (Bukkit.getOnlinePlayers().size() < Integer.getInteger("bench.worlds.players", 10)) this.fail("oyuncu dustu");
        if (TRAVEL) this.plugin.getLogger().info("DUNYA OLAY ICI: isinlanma " + this.trips + ", dogma " + this.respawns + ", chunk yukleme " + this.loads + ", chunk olayi " + this.chunks + ", acilip silinen dunya " + this.unloaded + ", oyuncu " + Bukkit.getOnlinePlayers().size());
        final int want = this.worlds.size() * ITEMS;
        final boolean ok = sum == want && this.errors.get() == 0;
        this.plugin.getLogger().info(String.format(java.util.Locale.ROOT, "DUNYA TESTI %s: esya %d/%d, hata %d, tasima %d, olay %d (dunya thread'inden %d), ana thread %.1f TPS, en uzun gorev %.0f ms", ok ? "TAMAM" : "BASARISIZ",
            sum, want, this.errors.get(), this.moves.get(), this.events.get(), this.foreign.get(), (Bukkit.getCurrentTick() - tick) / seconds, this.worstTask / 1e6));
        this.plugin.getLogger().info("DUNYA TPS:" + tps);
    }
}
