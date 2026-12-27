package bench;

import java.util.EnumMap;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockSpreadEvent;

/** Kiziltassiz piston farmi: truva-farmer'daki PistonHarvest'in sunucuya yaptirdigi isin aynisi, ciftci ve ada olmadan. */
final class PistonTest implements Listener {
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
    private final Map<Material, Long> harvested = new EnumMap<>(Material.class);
    private long missed;

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onGrow(final BlockGrowEvent event) { this.handle(event, event.getBlock(), event.getNewState().getType()); }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onSpread(final BlockSpreadEvent event) { this.handle(event, event.getBlock(), event.getNewState().getType()); }

    private void handle(final Cancellable event, final Block block, final Material type) {
        if (type != Material.SUGAR_CANE && type != Material.CACTUS && type != Material.MELON && type != Material.PUMPKIN) return;
        if (block.getWorld().getName().isEmpty() || !facingPiston(block)) { this.missed++; return; }
        if (block.getLocation().getWorld() == null) return; // ada aramasi konumu ister
        event.setCancelled(true);
        this.harvested.merge(type, 1L, Long::sum);
        if (type != Material.SUGAR_CANE && type != Material.CACTUS) return;
        final Block below = block.getRelative(BlockFace.DOWN);
        if (below.getType() == type && below.getBlockData() instanceof Ageable age && age.getAge() != 0) {
            age.setAge(0);
            below.setBlockData(age, false);
        }
    }

    private static boolean facingPiston(final Block block) {
        for (final BlockFace face : FACES) {
            final Block neighbour = block.getRelative(face);
            final Material type = neighbour.getType();
            if (type != Material.PISTON && type != Material.STICKY_PISTON) continue;
            final BlockData data = neighbour.getBlockData();
            if (data instanceof Directional directional && directional.getFacing() == face.getOppositeFace()) return true;
        }
        return false;
    }

    void report() { Bukkit.getLogger().info("PISTON TESTI: urun " + this.harvested + ", pistonsuz buyume " + this.missed + ", tick " + Bukkit.getCurrentTick()); }
}
