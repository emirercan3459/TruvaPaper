package bench;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * -Dbench.mine=n: gercekci box madeni. Herkes ayni 22x12x22 madenin ustunde, n tick'te bir yakinindan blok kirar; blok envantere girer,
 * kazmanin sayaci artar, maden -Dbench.mine.reset tick'te bir yenilenir (varsayilan 1200). Envanterde yalnizca iki yigin kalir.
 */
final class MineTest implements Listener {
    static final int SIZE = 22, HEIGHT = 12, X = 40, Y = -59, Z = 40; // sunucudaki madenler gibi
    private static final Material[] ORES = {Material.STONE, Material.STONE, Material.STONE, Material.COAL_ORE, Material.IRON_ORE, Material.DIAMOND_ORE};
    private final TruvaBench plugin;
    private final java.util.Random random = new java.util.Random(7);
    private final int reset = Integer.getInteger("bench.mine.reset", 1200);
    private int tick;
    private long broken, resetNanos, resets, longest;

    MineTest(final TruvaBench plugin) { this.plugin = plugin; }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, this.plugin);
        Bukkit.getScheduler().runTaskTimer(this.plugin, this::step, 1, 1);
    }

    private void step() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        final World world = Bukkit.getWorlds().getFirst();
        if (this.tick++ % this.reset == 0) {
            this.since = 0;
            if (Boolean.getBoolean("bench.mine.catamines")) { this.resets++; Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "catamines reset testmadeni"); }
            else this.fill(world);
        }
        int index = 0;
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final Location at = new Location(world, X + 2.5 + index % 7 * 3, Y + HEIGHT + 1, Z + 2.5 + index / 7 % 7 * 3);
            index++;
            if (player.getLocation().distanceSquared(at) > 25) {
                player.setGameMode(GameMode.SURVIVAL); player.setAllowFlight(true); player.setFlying(true); player.teleport(at);
                if (player.getInventory().getItemInMainHand().isEmpty()) player.getInventory().setItemInMainHand(ItemTest.item(this.plugin, Material.DIAMOND_PICKAXE));
                continue;
            }
            if ((this.tick + index) % Integer.getInteger("bench.mine") != 0) continue;
            final int x = clamp(at.getBlockX() + this.random.nextInt(9) - 4 - X), z = clamp(at.getBlockZ() + this.random.nextInt(9) - 4 - Z);
            for (int y = HEIGHT - 1; y >= 0; y--) {
                final Block block = world.getBlockAt(X + x, Y + y, Z + z);
                if (!block.isEmpty()) { player.breakBlock(block); break; }
            }
        }
    }

    private static int clamp(final int value) { return Math.max(0, Math.min(SIZE - 1, value)); }

    private void fill(final World world) {
        final long start = System.nanoTime();
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y < HEIGHT; y++) world.getBlockAt(X + x, Y + y, Z + z).setType(ORES[this.random.nextInt(ORES.length)], false);
        final long time = System.nanoTime() - start;
        this.resetNanos += time; this.longest = Math.max(this.longest, time); this.resets++;
    }

    @EventHandler
    public void onBreak(final BlockBreakEvent event) {
        final Player player = event.getPlayer();
        event.setDropItems(false);
        if (!Boolean.getBoolean("bench.mine.xp")) event.setExpToDrop(0); // kureler toplanmadigi icin birikir
        final ItemStack pick = player.getInventory().getItemInMainHand();
        for (final ItemStack drop : event.getBlock().getDrops(pick, player)) if (!player.getInventory().addItem(drop).isEmpty()) { for (int i = 1; i < 36; i++) player.getInventory().setItem(i, null); }
        final ItemMeta meta = pick.getItemMeta();
        final NamespacedKey key = new NamespacedKey(this.plugin, "kirilan");
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, meta.getPersistentDataContainer().getOrDefault(key, PersistentDataType.INTEGER, 0) + 1);
        pick.setItemMeta(meta);
        this.broken++;
    }

    private int since = 1000;
    private double worst, sum, otherWorst, otherSum;
    private int count, otherCount;

    /** Yenilemeden sonraki 40 tick ile geri kalanlarin suresi. Ilk yenileme isinma sayilir. */
    @EventHandler
    public void onTick(final com.destroystokyo.paper.event.server.ServerTickEndEvent event) {
        if (this.resets < 2) return;
        final double time = event.getTickDuration();
        if (this.since++ < 40) { this.worst = Math.max(this.worst, time); this.sum += time; this.count++; }
        else { this.otherWorst = Math.max(this.otherWorst, time); this.otherSum += time; this.otherCount++; }
    }

    void report() {
        System.out.printf("DUNYA PISTON (yenileme): sonraki 40 tick ort. %.1f ms, en uzun %.1f ms; diger tickler ort. %.1f ms, en uzun %.1f ms%n", this.sum / Math.max(1, this.count), this.worst, this.otherSum / Math.max(1, this.otherCount), this.otherWorst);
         System.out.println("DUNYA PISTON (maden): kirilan " + this.broken + ", yenileme " + this.resets + ", ort. " + this.resetNanos / Math.max(1, this.resets) / 100000 / 10.0 + " ms, en uzun " + this.longest / 100000 / 10.0 + " ms"); }
}
