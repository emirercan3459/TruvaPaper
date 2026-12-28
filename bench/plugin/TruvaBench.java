package bench;

import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Test eklentisi. -Dbench.visibility=true: gorunurlugu her yoldan degistirir. -Dbench.hopper=true: hopper olayini dinler. -Dbench.snapshot=true: SnapshotTest. -Dbench.worlds=true: WorldTest. -Dbench.piston=true: PistonTest. */
public final class TruvaBench extends JavaPlugin implements Listener {
    private final Random random = new Random(42);
    private long moves;

    @Override
    public void onEnable() {
        if (Boolean.getBoolean("bench.spawn")) this.spawn = new SpawnTest(this);
        if (Boolean.getBoolean("bench.hopper")) Bukkit.getPluginManager().registerEvents(this, this);
        if (Boolean.getBoolean("bench.piston")) Bukkit.getPluginManager().registerEvents(this.piston = new PistonTest(), this);
        if (Boolean.getBoolean("bench.snapshot")) new SnapshotTest(this).start();
        if (Integer.getInteger("bench.mine", 0) > 0) (this.mine = new MineTest(this)).start();
        if (Integer.getInteger("bench.items", 0) > 0) new ItemTest(this).start();
        if (Boolean.getBoolean("bench.islands")) new IslandTest(this).start();
        if (Boolean.getBoolean("bench.worlds")) new WorldTest(this).start();
        if (Boolean.getBoolean("bench.visibility")) Bukkit.getScheduler().runTaskTimer(this, this::change, 1, 1);
    }

    private PistonTest piston;
    private MineTest mine;
    private SpawnTest spawn;
    private int scaled, wrong;

    @Override
    public void onDisable() { if (this.scaled > 0) System.out.println("DUNYA PISTON (boyut): denenen " + this.scaled + ", yanlis " + this.wrong); if (this.piston != null) this.piston.report(); if (this.spawn != null) this.spawn.report(); if (this.mine != null) this.mine.report(); }

    @EventHandler
    public void onMove(final InventoryMoveItemEvent event) {
        if (event.getItem().getAmount() > 0 && event.getSource().getHolder() != null) this.moves++;
    }

    private void change() {
        final List<Player> players = List.copyOf(Bukkit.getOnlinePlayers());
        if (players.isEmpty()) return;
        final Player player = players.get(this.random.nextInt(players.size()));
        final List<Entity> entities = player.getWorld().getEntities();
        final Entity entity = entities.get(this.random.nextInt(entities.size()));
        if (entity instanceof final org.bukkit.entity.LivingEntity living) { // ozellikler: gercek degisiklik, geri alma, ayni tick'te ikisi
            final var speed = living.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
            final double base = speed.getBaseValue();
            speed.setBaseValue(base * 1.5);
            if (this.random.nextBoolean()) speed.setBaseValue(base);
            if (this.random.nextInt(3) == 0) living.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED, 1 + this.random.nextInt(20), 1));
            // Boyut degisince carpisma kutusu da degismeli (zirh askisi yamasi bunu bir kez kaciriyordu)
            final var scale = living.getAttribute(org.bukkit.attribute.Attribute.SCALE);
            if (living instanceof final org.bukkit.entity.ArmorStand stand) {
                final double size = 0.5 + this.random.nextInt(3) * 0.5; scale.setBaseValue(size);
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (!stand.isValid() || !stand.isTicking() || stand.isMarker() || scale.getBaseValue() != size) return;
                    final double expected = (stand.isSmall() ? 0.9875 : 1.975) * size;
                    this.scaled++; if (Math.abs(stand.getHeight() - expected) > 0.01) { this.wrong++; this.getLogger().warning("BOYUT YANLIS " + expected + " yerine " + stand.getHeight()); }
                }, 45);
            }
        }
        for (int i = 0; i < 10; i++) { // git gel: ayni yere donen aski, altindaki blogu eski yerinden hatirlamamali
            final Entity stand = entities.get(this.random.nextInt(entities.size()));
            if (!(stand instanceof org.bukkit.entity.ArmorStand) || stand.isInsideVehicle()) continue;
            final Location home = stand.getLocation();
            stand.teleport(home.clone().add(this.random.nextInt(9) - 4, 0, this.random.nextInt(9) - 4));
            final int wait = this.random.nextInt(4);
            if (wait == 0) stand.teleport(home); else Bukkit.getScheduler().runTaskLater(this, () -> { if (stand.isValid()) stand.teleport(home); }, wait);
        }
        switch (this.random.nextInt(10)) {
            case 0, 1 -> player.hideEntity(this, entity);
            case 2, 3 -> { if (this.random.nextBoolean()) player.showEntity(this, entity); else entities.forEach(e -> player.showEntity(this, e)); }
            case 4 -> { if (!(entity instanceof Player)) entity.setVisibleByDefault(!entity.isVisibleByDefault()); }
            case 5 -> { if (this.random.nextInt(10) == 0) player.setSendViewDistance(2 + this.random.nextInt(5)); }
            case 6 -> { if (this.random.nextInt(5) == 0) player.teleport(new Location(player.getWorld(), this.random.nextInt(260) - 60, -60, this.random.nextInt(260) - 60)); }
            case 7 -> { // izleyici: oyuncunun kimlere gorunecegi hem modla hem kamerayla degisir
                if (this.random.nextInt(2) == 0) player.setGameMode(this.random.nextInt(3) == 0 ? GameMode.SPECTATOR : GameMode.CREATIVE);
                if (player.getGameMode() == GameMode.SPECTATOR) player.setSpectatorTarget(this.random.nextBoolean() && entity != player ? entity : null);
            }
            case 8 -> { if (!(entity instanceof Player)) entity.teleport(entity.getLocation().add(this.random.nextInt(9) - 4, 0, this.random.nextInt(9) - 4)); }
            default -> {
                final Entity other = entities.get(this.random.nextInt(entities.size()));
                if (!entity.getPassengers().isEmpty()) entity.eject();
                else if (other != entity && !(other instanceof Player) && !(entity instanceof Player)) entity.addPassenger(other);
            }
        }
    }
}
