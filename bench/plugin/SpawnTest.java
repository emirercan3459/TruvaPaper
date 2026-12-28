package bench;

import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

/** S=spawn: arazinin cok ustunde bir ada. Dogan moblari sayar ve hemen siler, boylece kac mob dogdugu iki jar arasinda karsilastirilabilir. */
final class SpawnTest implements Listener {

    private static final int Y = 220, SIZE = 80;
    private final TruvaBench plugin;
    private final World world = Bukkit.getWorlds().get(0);
    private final Map<String, Integer> counts = new TreeMap<>();
    private final int start = Bukkit.getCurrentTick();
    private int island, ground;

    SpawnTest(final TruvaBench plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) this.world.getBlockAt(x, Y, z).setType(x < 8 && z < 8 ? Material.WATER : Material.GRASS_BLOCK, false);
        // Oyuncular adanin yaninda, iki yukseklikte: hem ada hem arazi mob dogma mesafesinde
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int i = 0;
            for (final Player player : Bukkit.getOnlinePlayers()) {
                player.setGameMode(GameMode.CREATIVE); player.setAllowFlight(true); player.setFlying(true);
                player.teleport(new Location(this.world, i / 2 * 40 - 20, i % 2 == 0 ? Y + 40 : 130, -20)); i++;
            }
        }, 1, 20);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(final CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        Bukkit.getScheduler().runTask(this.plugin, () -> event.getEntity().remove());
        if (Bukkit.getCurrentTick() - this.start < 2000) return; // chunk'lar sprint sirasinda yuklenir, o surede sayma
        this.counts.merge(event.getEntityType().getKey().getKey(), 1, Integer::sum);
        if (event.getLocation().getBlockY() >= Y - 5) this.island++; else this.ground++;
    }

    void report() {
        System.out.println("DUNYA PISTON (dogan mob): adada " + this.island + ", arazide " + this.ground + " " + this.counts);
    }
}
