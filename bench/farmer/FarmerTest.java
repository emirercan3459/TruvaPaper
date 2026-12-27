package bench;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.plugin.java.JavaPlugin;
import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.database.objects.Island;
import xyz.geik.farmer.Main;
import xyz.geik.farmer.api.managers.FarmerManager;
import xyz.geik.farmer.helpers.WorldHelper;
import xyz.geik.farmer.model.Farmer;
import xyz.geik.farmer.model.inventory.FarmerItem;

/** Gercek BSkyBlock adalari ve gercek Farmer: her adaya pistonlu kamis tarlasi kurar, iptal edilen buyume ile ciftcideki urunu karsilastirir. */
public final class FarmerTest extends JavaPlugin implements Listener {
    private static final int SIZE = 12;
    private final Map<String, Farmer> farmers = new HashMap<>();
    private final AtomicLong harvested = new AtomicLong(), dropped = new AtomicLong(), worldThread = new AtomicLong();
    private final AtomicInteger errors = new AtomicInteger();
    private World islands;
    private int menus, opened;

    @Override
    public void onEnable() {
        Bukkit.getScheduler().runTaskTimer(this, this::step, 20, 20);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void step() {
        this.islands = Bukkit.getWorld("bskyblock_world");
        if (this.islands == null || Main.getIntegration() == null) return;
        if (!WorldHelper.allowedWorlds.contains("bskyblock_world")) {
            WorldHelper.allowedWorlds.add("bskyblock_world");
            this.islands.setGameRule(org.bukkit.GameRule.RANDOM_TICK_SPEED, 200);
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final Island island = BentoBox.getInstance().getIslands().getIsland(this.islands, player.getUniqueId());
            if (island == null) { player.setOp(true); player.performCommand("island create default"); continue; }
            if (!this.farmers.containsKey(island.getUniqueId())) this.build(player, island);
            else if (this.menus++ % 7 == 0) {
                player.performCommand("farmer");
                if (player.getOpenInventory().getTopInventory().getSize() > 5) this.opened++;
                player.closeInventory();
            }
        }
    }

    private void build(final Player player, final Island island) {
        final Location at = island.getCenter().clone().add(8, 0, 8);
        if (!at.getChunk().isLoaded()) return;
        final Farmer farmer = new Farmer(island.getUniqueId(), 0, player.getUniqueId());
        farmer.getInv().setCapacity(1_000_000_000L);
        FarmerManager.getFarmers().put(island.getUniqueId(), farmer);
        final Directional piston = (Directional) Material.PISTON.createBlockData();
        piston.setFacing(BlockFace.EAST);
        for (int x = 0; x < SIZE; x += 4) for (int z = 0; z < SIZE; z++) {
            for (int dx = 0; dx < 4; dx++) at.clone().add(x + dx, -1, z).getBlock().setType(Material.STONE, false);
            for (int dx = 0; dx < 4; dx++) at.clone().add(x + dx, 0, z).getBlock().setType(dx == 2 ? Material.WATER : Material.DIRT, false);
            at.clone().add(x + 1, 1, z).getBlock().setType(Material.SUGAR_CANE, false);
            at.clone().add(x, 2, z).getBlock().setBlockData(piston, false);
        }
        player.teleport(at.clone().add(0, 6, 0));
        this.farmers.put(island.getUniqueId(), farmer);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGrow(final BlockGrowEvent event) {
        if (event.getBlock().getWorld() != this.islands || event.getNewState().getType() != Material.SUGAR_CANE) return;
        if (!event.isCancelled()) { this.dropped.incrementAndGet(); return; }
        this.harvested.incrementAndGet();
        if (!Thread.currentThread().getName().equals("Server thread")) this.worldThread.incrementAndGet();
        if (event.getBlock().getType() != Material.AIR && this.errors.incrementAndGet() < 5) this.getLogger().severe("HATA iptal edilen kamis yine de buyudu");
    }

    @Override
    public void onDisable() {
        long stock = 0;
        for (final Farmer farmer : this.farmers.values()) for (final FarmerItem item : farmer.getInv().getItems()) if (item.getMaterial().name().equals("SUGAR_CANE")) stock += item.getAmount();
        final boolean ok = stock == this.harvested.get() && stock > 0 && this.errors.get() == 0;
        this.getLogger().info("DUNYA CIFTCI " + (ok ? "TAMAM" : "BASARISIZ") + ": ada " + this.farmers.size() + ", iptal edilen buyume " + this.harvested + " (dunya thread'inden " + this.worldThread
            + "), ciftcideki kamis " + stock + ", normal buyuyen " + this.dropped + ", acilan menu " + this.opened + ", hata " + this.errors);
    }
}
