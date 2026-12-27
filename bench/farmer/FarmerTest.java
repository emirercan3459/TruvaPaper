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

    /** Bilerek kilitsiz cuzdan: iki thread ayni anda girerse para tutmaz */
    private final Map<String, Double> wallet = new HashMap<>();
    private final java.util.concurrent.atomic.DoubleAdder expected = new java.util.concurrent.atomic.DoubleAdder();
    private final AtomicLong wheat = new AtomicLong(), soldWheat = new AtomicLong(), soldCane = new AtomicLong(), sales = new AtomicLong(), worldSales = new AtomicLong();

    @Override
    public void onLoad() {
        final Object economy = java.lang.reflect.Proxy.newProxyInstance(this.getClassLoader(), new Class<?>[] {net.milkbowl.vault.economy.Economy.class}, (proxy, method, args) -> switch (method.getName()) {
            case "isEnabled", "hasAccount", "createPlayerAccount" -> true;
            case "getName" -> "TestPara";
            case "hashCode" -> 1;
            case "equals" -> proxy == args[0];
            case "toString" -> "TestPara";
            case "getBalance" -> this.wallet.getOrDefault(name(args[0]), 0D);
            case "depositPlayer" -> {
                final double amount = (Double) args[args.length - 1];
                this.wallet.put(name(args[0]), this.wallet.getOrDefault(name(args[0]), 0D) + amount);
                yield new net.milkbowl.vault.economy.EconomyResponse(amount, 0, net.milkbowl.vault.economy.EconomyResponse.ResponseType.SUCCESS, "");
            }
            default -> throw new UnsupportedOperationException(method.getName());
        });
        Bukkit.getServicesManager().register(net.milkbowl.vault.economy.Economy.class, (net.milkbowl.vault.economy.Economy) economy, this, org.bukkit.plugin.ServicePriority.Highest);
    }

    private static String name(final Object player) { return player instanceof org.bukkit.OfflinePlayer p ? p.getUniqueId().toString() : player.toString(); }

    private static FarmerItem item(final Farmer farmer, final String name) {
        for (final FarmerItem item : farmer.getInv().getItems()) if (item.getMaterial().name().equals(name)) return item;
        throw new IllegalStateException(name);
    }

    /** Ayni ciftciye hem ana thread hem dunya thread'i esya dusurur ve satis yapar */
    private void trade(final Player player, final Farmer farmer, final Location at) {
        final java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        final int amount = 1 + random.nextInt(8);
        this.wheat.addAndGet(amount);
        if (at.getWorld().dropItem(at, new org.bukkit.inventory.ItemStack(Material.WHEAT, amount)).isValid() && this.errors.incrementAndGet() < 5) this.getLogger().severe("HATA bugday yerde kaldi");
        if (random.nextInt(4) != 0) return;
        final boolean cane = random.nextBoolean();
        final FarmerItem item = item(farmer, cane ? "SUGAR_CANE" : "WHEAT");
        final long before = item.getAmount();
        Bukkit.getPluginManager().callEvent(new xyz.geik.farmer.api.handlers.FarmerItemSellEvent(farmer, item, player));
        final long sold = before - item.getAmount();
        (cane ? this.soldCane : this.soldWheat).addAndGet(sold);
        this.expected.add(sold * item.getPrice() * (1 - farmer.getLevel().getTax() / 100));
        this.sales.incrementAndGet();
        if (!Thread.currentThread().getName().equals("Server thread")) this.worldSales.incrementAndGet();
    }

    private void tick() {
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final Farmer farmer = this.byPlayer.get(player.getUniqueId());
            if (farmer != null) this.trade(player, farmer, this.fields.get(farmer.getRegionID()));
        }
    }

    private final Map<java.util.UUID, Farmer> byPlayer = new HashMap<>();
    private final Map<String, Location> fields = new HashMap<>();

    @Override
    public void onEnable() {
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20, 1);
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
        this.fields.put(island.getUniqueId(), at.clone().add(0, 3, 0));
        this.byPlayer.put(player.getUniqueId(), farmer);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGrow(final BlockGrowEvent event) {
        if (event.getBlock().getWorld() != this.islands || event.getNewState().getType() != Material.SUGAR_CANE) return;
        if (!event.isCancelled()) { this.dropped.incrementAndGet(); return; }
        this.harvested.incrementAndGet();
        if (!Thread.currentThread().getName().equals("Server thread")) this.worldThread.incrementAndGet();
        if (event.getBlock().getType() != Material.AIR && this.errors.incrementAndGet() < 5) this.getLogger().severe("HATA iptal edilen kamis yine de buyudu");
        for (final Map.Entry<java.util.UUID, Farmer> entry : this.byPlayer.entrySet()) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) this.trade(player, entry.getValue(), this.fields.get(entry.getValue().getRegionID()));
        }
    }

    @Override
    public void onDisable() {
        long cane = 0, stored = 0;
        for (final Farmer farmer : this.farmers.values()) { cane += item(farmer, "SUGAR_CANE").getAmount(); stored += item(farmer, "WHEAT").getAmount(); }
        final long stock = cane + this.soldCane.get();
        double money = 0;
        for (final java.util.UUID id : this.byPlayer.keySet()) money += this.wallet.getOrDefault(id.toString(), 0D);
        final boolean trade = stored + this.soldWheat.get() == this.wheat.get() && this.sales.get() > 0 && money > 0 && Math.abs(money - this.expected.sum()) < 0.01;
        this.getLogger().info(String.format(java.util.Locale.ROOT, "DUNYA SATIS %s: dusen bugday %d, ciftcide %d + satilan %d, satis %d (dunya thread'inden %d), para %.2f, beklenen %.2f",
            trade ? "TAMAM" : "BASARISIZ", this.wheat.get(), stored, this.soldWheat.get(), this.sales.get(), this.worldSales.get(), money, this.expected.sum()));
        final boolean ok = trade && stock == this.harvested.get() && stock > 0 && this.errors.get() == 0;
        this.getLogger().info("DUNYA CIFTCI " + (ok ? "TAMAM" : "BASARISIZ") + ": ada " + this.farmers.size() + ", iptal edilen buyume " + this.harvested + " (dunya thread'inden " + this.worldThread
            + "), ciftcideki + satilan kamis " + stock + ", normal buyuyen " + this.dropped + ", acilan menu " + this.opened + ", hata " + this.errors);
    }
}
