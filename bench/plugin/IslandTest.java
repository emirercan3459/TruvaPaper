package bench;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Hopper;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.entity.Cow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Ada testi: ayni dunyada birbirinden uzak adalar, ilki cok agir. Her ada icin mob TPS'i, kiziltas saati ve hopper hizi. Hizlar ada icinde ayni oranda kalmali, esya kaybolmamali. */
final class IslandTest implements Listener {
    private static final int COUNT = 5, GAP = 512, ITEMS = 64, Y = -60, MOBS = Integer.getInteger("bench.islands.mobs", 2500), SECONDS = Integer.getInteger("bench.islands.seconds", 20);
    private final JavaPlugin plugin;
    private final List<Island> islands = new ArrayList<>();
    private World world;
    private boolean counting;

    private static final class Island { int x, startAge, wires, moves; Cow cow; final List<Block> hoppers = new ArrayList<>(); }

    IslandTest(final JavaPlugin plugin) { this.plugin = plugin; }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, this.plugin);
        Bukkit.getScheduler().runTaskLater(this.plugin, this::build, 160);
        Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            this.counting = true;
            final long start = System.nanoTime();
            final int tick = Bukkit.getCurrentTick();
            this.islands.forEach(i -> i.startAge = i.cow.getTicksLived());
            Bukkit.getScheduler().runTaskTimer(this.plugin, task -> { if (System.nanoTime() - start > SECONDS * 1_000_000_000L) { task.cancel(); this.finish(start, tick); } }, 1, 1);
        }, 160 + Integer.getInteger("bench.islands.settle", 240));
    }

    private void build() {
        this.world = Bukkit.getWorlds().get(0);
        for (int n = 0; n < COUNT; n++) {
            final Island island = new Island();
            island.x = n * GAP + (n == 0 ? 0 : 0);
            for (int cx = 0; cx < 4; cx++) for (int cz = 0; cz < 4; cz++) this.world.addPluginChunkTicket((island.x >> 4) + cx, cz, this.plugin);
            island.cow = this.world.spawn(new Location(this.world, island.x + 40.5, Y, 40.5), Cow.class, cow -> { cow.setAI(false); cow.setPersistent(true); cow.setInvulnerable(true); });
            // Tekrarlayici halkasi: 8 tick'te bir doner
            final int x = island.x + 50;
            for (final int[] at : new int[][] {{0, 0}, {2, 0}, {2, 1}, {0, 1}}) this.world.getBlockAt(x + at[0], Y, 50 + at[1]).setType(Material.REDSTONE_WIRE);
            for (int z = 0; z < 2; z++) {
                final Repeater repeater = (Repeater) Material.REPEATER.createBlockData();
                repeater.setDelay(2);
                repeater.setFacing(z == 0 ? BlockFace.WEST : BlockFace.EAST);
                this.world.getBlockAt(x + 1, Y, 50 + z).setBlockData(repeater);
            }
            final Block starter = this.world.getBlockAt(x - 1, Y, 50);
            Bukkit.getScheduler().runTaskLater(this.plugin, () -> starter.setType(Material.REDSTONE_BLOCK), 10);
            Bukkit.getScheduler().runTaskLater(this.plugin, () -> starter.setType(Material.AIR), 12);
            // Hopper halkasi
            final BlockFace[] faces = {BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH};
            final int[][] at = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (int i = 0; i < 4; i++) {
                final Block block = this.world.getBlockAt(island.x + 30 + at[i][0], Y, 50 + at[i][1]);
                final org.bukkit.block.data.type.Hopper data = (org.bukkit.block.data.type.Hopper) Material.HOPPER.createBlockData();
                data.setFacing(faces[i]);
                block.setBlockData(data);
                island.hoppers.add(block);
            }
            ((Hopper) island.hoppers.get(0).getState(false)).getInventory().addItem(new ItemStack(Material.DIAMOND, ITEMS));
            final EntityType[] types = {EntityType.VILLAGER, EntityType.ZOMBIE, EntityType.COW, EntityType.SHEEP};
            for (int i = 0; i < (n == 0 ? MOBS : 40); i++) {
                final LivingEntity mob = (LivingEntity) this.world.spawnEntity(new Location(this.world, island.x + 4 + i % 20, Y, 4 + i / 20 % 20), types[i % 4]);
                mob.setPersistent(true); mob.setRemoveWhenFarAway(false); mob.setInvulnerable(true);
            }
            this.islands.add(island);
        }
    }

    private Island at(final Block block) { final int n = block.getX() / GAP; return n < this.islands.size() ? this.islands.get(n) : null; }

    @EventHandler
    public void onRedstone(final BlockRedstoneEvent event) {
        if (this.counting && event.getBlock().getType() == Material.REDSTONE_WIRE && (event.getOldCurrent() == 0) != (event.getNewCurrent() == 0)) this.at(event.getBlock()).wires++;
    }

    @EventHandler
    public void onMove(final InventoryMoveItemEvent event) {
        if (this.counting) this.at(event.getSource().getLocation().getBlock()).moves++;
    }

    private void finish(final long start, final int tick) {
        this.counting = false;
        final double seconds = (System.nanoTime() - start) / 1e9;
        final StringBuilder text = new StringBuilder();
        double clock = 0, hopper = 0;
        boolean ok = true;
        for (int n = COUNT - 1; n >= 0; n--) {
            final Island island = this.islands.get(n);
            final int age = island.cow.getTicksLived() - island.startAge;
            int items = 0;
            for (final Block block : island.hoppers) for (final ItemStack item : ((Hopper) block.getState(false)).getInventory()) if (item != null) items += item.getAmount();
            final double c = (double) island.wires / age, h = (double) island.moves / age;
            if (n == COUNT - 1) { clock = c; hopper = h; }
            // Az tick'te kenar etkisi olur: bir saat turu ve bir hopper turu kadar pay
            final boolean same = Math.abs(c - clock) * age <= 10 && Math.abs(h - hopper) * age <= 10 && island.wires > 0 && island.moves > 0 && items == ITEMS;
            ok &= same;
            text.insert(0, String.format(Locale.ROOT, " | ada%d%s %.1f TPS, saat %.3f, hopper %.3f, esya %d%s", n, n == 0 ? "(agir)" : "", age / seconds, c, h, items, same ? "" : " UYUSMUYOR"));
        }
        this.plugin.getLogger().info(String.format(Locale.ROOT, "DUNYA ADALAR %s: ana thread %.1f TPS, tick ort. %.1f ms%s", ok ? "TAMAM" : "BASARISIZ", (Bukkit.getCurrentTick() - tick) / seconds, Bukkit.getAverageTickTime(), text));
        this.plugin.getLogger().info("DUNYA TPS: bitti");
    }
}
