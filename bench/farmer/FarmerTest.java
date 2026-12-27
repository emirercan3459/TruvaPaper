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
import xyz.geik.farmer.Main;
import xyz.geik.farmer.api.managers.FarmerManager;
import xyz.geik.farmer.helpers.WorldHelper;
import xyz.geik.farmer.model.Farmer;
import xyz.geik.farmer.model.inventory.FarmerItem;

/** Gercek BSkyBlock adalari ve gercek Farmer: her adaya pistonlu kamis tarlasi kurar, iptal edilen buyume ile ciftcideki urunu karsilastirir. */
public final class FarmerTest extends JavaPlugin implements Listener {
    record Place(String getUniqueId, Location getCenter) {}

    /** Ada eklentisi: SuperiorSkyblock2 veya BentoBox + BSkyBlock */
    interface Islands { String world(); Place of(Player player, World world); void create(Player player); }

    private static final class Bento implements Islands {
        @Override public String world() { return "bskyblock_world"; }
        @Override public Place of(final Player player, final World w) {
            final var island = world.bentobox.bentobox.BentoBox.getInstance().getIslands().getIsland(w, player.getUniqueId());
            return island == null ? null : new Place(island.getUniqueId(), island.getCenter());
        }
        @Override public void create(final Player player) { player.performCommand("island create default"); }
    }

    private static final class Superior implements Islands {
        private int tries;
        @Override public String world() { return "SuperiorWorld"; }
        @Override public Place of(final Player player, final World world) {
            final var island = com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getPlayer(player).getIsland();
            return island == null || com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getIslandAt(island.getCenter(com.bgsoftware.superiorskyblock.api.world.Dimension.getByName("NORMAL"))) != island ? null : new Place(island.getUniqueId().toString(), island.getCenter(com.bgsoftware.superiorskyblock.api.world.Dimension.getByName("NORMAL")));
        }
        @Override public void create(final Player player) {
            final var old = com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getPlayer(player).getIsland();
            if (old != null) { // olusturuldu ama yerinde bulunamiyor
                final Location center = old.getCenter(com.bgsoftware.superiorskyblock.api.world.Dimension.getByName("NORMAL"));
                final var there = com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getIslandAt(center);
                if (this.tries++ % 50 == 0) System.out.println("BEKLENEN ada " + old.getName() + " merkez " + center.toVector() + " orada bulunan: " + (there == null ? "yok" : there.getName() + " " + there.getCenter(com.bgsoftware.superiorskyblock.api.world.Dimension.getByName("NORMAL")).toVector()));
                return;
            }
            com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.createIsland(com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getPlayer(player), "normal", java.math.BigDecimal.ZERO, org.bukkit.block.Biome.PLAINS, "ada" + player.getName());
        }
    }

    private Islands plugin;

    private static final int SIZE = 12;
    private final Map<String, Farmer> farmers = new HashMap<>();
    private final AtomicLong harvested = new AtomicLong(), dropped = new AtomicLong(), worldThread = new AtomicLong();
    private final AtomicInteger errors = new AtomicInteger();
    private World islands;
    private boolean ready;
    private final java.util.List<org.bukkit.entity.Cow> cows = new java.util.ArrayList<>();
    private int[] ages;
    private int steps;
    private long since;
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
        final org.bukkit.entity.Item drop = at.getWorld().dropItem(at, new org.bukkit.inventory.ItemStack(Material.WHEAT, amount));
        if (drop.isValid()) {
            final int n = this.errors.incrementAndGet();
            if (n < 5 || n % 20 == 0) this.getLogger().severe("HATA bugday yerde kaldi: " + n + ". tick " + Bukkit.getCurrentTick() + " kurulus " + this.builtAt.get(farmer.getRegionID()) + " " + player.getName() + " " + drop.getItemStack()
                + " bolge " + Main.getIntegration().getRegionID(at) + " kayitli " + FarmerManager.getFarmers().containsKey(farmer.getRegionID()) + " ayni " + (FarmerManager.getFarmers().get(farmer.getRegionID()) == farmer) + " stok " + item(farmer, "WHEAT").getAmount() + "/" + farmer.getInv().getCapacity() + " durum " + farmer.getState());
        }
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
    private final Map<String, Integer> builtAt = new HashMap<>();
    private final Map<String, Location> fields = new HashMap<>();

    @Override
    public void onEnable() {
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20, 1);
        Bukkit.getScheduler().runTaskTimer(this, this::step, 20, 20);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private int waiting;

    private void step() {
        if (this.ages == null && this.cows.size() == 10 && this.steps++ == 10) { this.ages = this.cows.stream().mapToInt(org.bukkit.entity.Entity::getTicksLived).toArray(); this.since = System.nanoTime(); }
        if (this.plugin == null) this.plugin = Bukkit.getPluginManager().isPluginEnabled("SuperiorSkyblock2") ? new Superior() : new Bento();
        this.islands = Bukkit.getWorld(this.plugin.world());
        if (this.islands == null || Main.getIntegration() == null) return;
        if (!this.ready) {
            this.ready = true;
            WorldHelper.allowedWorlds.add(this.plugin.world());
            this.islands.setGameRule(org.bukkit.GameRule.RANDOM_TICK_SPEED, SCHEM == null ? 200 : 0);
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final Place island = this.plugin.of(player, this.islands);
            if (SCHEM != null && !this.farmers.containsKey(island == null ? null : island.getUniqueId()) && ++this.waiting % 100 == 0) {
                this.getLogger().info("BEKLENEN " + player.getName() + " konum " + player.getLocation().toVector() + " " + player.getWorld().getName() + " ada " + (island == null ? "yok" : island.getCenter().toVector() + " chunk yuklu: " + island.getCenter().clone().add(-22, 6, -22).getChunk().isLoaded()));
            }
            if (island == null) { player.setOp(true); this.plugin.create(player); continue; }
            if (!this.farmers.containsKey(island.getUniqueId())) { this.build(player, island); if (SCHEM != null) return; }
            else if (SCHEM == null && this.menus++ % 7 == 0) {
                player.performCommand("farmer");
                if (player.getOpenInventory().getTopInventory().getSize() > 5) this.opened++;
                player.closeInventory();
            }
        }
    }

    /** -Dbench.farmer.schem=dosya (schem.py ciktisi): her adaya bu farm kurulur, baska yuk olmaz. Olcum icin, her sey hazir olunca "DUNYA KURULDU" yazar */
    private static final String SCHEM = System.getProperty("bench.farmer.schem");
    private final AtomicLong melons = new AtomicLong();
    private org.bukkit.block.data.BlockData[] palette;
    private int[] size;
    private short[] blocks;

    private void paste(final Player player, final Place island) {
        final Location at = island.getCenter().clone().add(-22, 6, -22);
        if (!at.getChunk().isLoaded()) return;
        com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI.getPlayer(player).getIsland().setIslandSize(60);
        if (this.blocks == null) try (final java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(SCHEM)))) {
            this.size = new int[] {in.readInt(), in.readInt(), in.readInt()};
            this.palette = new org.bukkit.block.data.BlockData[in.readInt()];
            for (int i = 0; i < this.palette.length; i++) this.palette[i] = Bukkit.createBlockData(in.readUTF());
            this.blocks = new short[this.size[0] * this.size[1] * this.size[2]];
            for (int i = 0; i < this.blocks.length; i++) this.blocks[i] = in.readShort();
        } catch (final java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        int i = 0;
        for (int y = 0; y < this.size[1]; y++) for (int z = 0; z < this.size[2]; z++) for (int x = 0; x < this.size[0]; x++) {
            final org.bukkit.block.data.BlockData data = this.palette[this.blocks[i++]];
            if (!data.getMaterial().isAir()) at.getWorld().getBlockAt(at.getBlockX() + x, at.getBlockY() + y, at.getBlockZ() + z).setBlockData(data, false);
        }
        player.teleport(at.clone().add(22, this.size[1] + 2, 22));
        final Farmer farmer = new Farmer(island.getUniqueId(), 0, player.getUniqueId());
        farmer.getInv().setCapacity(1_000_000_000L);
        FarmerManager.getFarmers().put(island.getUniqueId(), farmer);
        this.farmers.put(island.getUniqueId(), farmer);
        if (this.farmers.size() == Bukkit.getOnlinePlayers().size()) {
            this.islands.setGameRule(org.bukkit.GameRule.RANDOM_TICK_SPEED, Integer.getInteger("bench.farmer.speed", 3));
            this.getLogger().info("DUNYA KURULDU: " + this.farmers.size() + " ada");
        }
    }

    private void build(final Player player, final Place island) {
        if (SCHEM != null) { this.paste(player, island); return; }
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
        // -Dbench.farmer.mobs=n: ilk kurulan ada cok agir olur. Her adada bir inek adanin kac TPS'te oldugunu gosterir
        for (int i = 0; this.farmers.isEmpty() && i < Integer.getInteger("bench.farmer.mobs", 0); i++) {
            final org.bukkit.entity.LivingEntity mob = (org.bukkit.entity.LivingEntity) at.getWorld().spawnEntity(at.clone().add(i % 10, 0.2, -20 + i / 10 % 10), i % 2 == 0 ? org.bukkit.entity.EntityType.VILLAGER : org.bukkit.entity.EntityType.SHEEP);
            mob.setInvulnerable(true); mob.setPersistent(true); mob.setGravity(false);
        }
        this.cows.add(at.getWorld().spawn(at.clone().add(-2, 4, 0), org.bukkit.entity.Cow.class, cow -> { cow.setAI(false); cow.setGravity(false); cow.setInvulnerable(true); cow.setPersistent(true); }));
        this.farmers.put(island.getUniqueId(), farmer);
        this.builtAt.put(island.getUniqueId(), Bukkit.getCurrentTick());
        this.fields.put(island.getUniqueId(), at.clone().add(0, 3, 0));
        this.byPlayer.put(player.getUniqueId(), farmer);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGrow(final BlockGrowEvent event) {
        if (event.getBlock().getWorld() == this.islands && event.getNewState().getType() == Material.MELON) (event.isCancelled() ? this.melons : this.dropped).incrementAndGet();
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
        if (SCHEM != null) {
            long slices = 0;
            for (final Farmer farmer : this.farmers.values()) slices += item(farmer, "MELON_SLICE").getAmount();
            final long n = this.melons.get();
            this.getLogger().info("DUNYA PISTON FARMI " + (n > 0 && slices >= 3 * n && slices <= 7 * n ? "TAMAM" : "BASARISIZ") + ": ada " + this.farmers.size() + ", hasat " + n + ", ciftcide dilim " + slices + ", yerinde buyuyen " + this.dropped);
            return;
        }
        if (this.ages != null) {
            final StringBuilder tps = new StringBuilder("DUNYA ADA TPS:");
            for (int i = 0; i < this.ages.length; i++) tps.append(String.format(java.util.Locale.ROOT, " %.1f", (this.cows.get(i).getTicksLived() - this.ages[i]) / ((System.nanoTime() - this.since) / 1e9)));
            this.getLogger().info(tps + String.format(java.util.Locale.ROOT, ", tick ort. %.1f ms", Bukkit.getAverageTickTime()));
            for (int i = 0; i < this.ages.length; i++) {
                final org.bukkit.entity.Cow cow = this.cows.get(i);
                if (cow.getTicksLived() - this.ages[i] >= 40) continue;
                String region = "?";
                try { region = (String) Class.forName("net.truva.truvapaper.world.FairRegions").getMethod("describe", Location.class).invoke(null, cow.getLocation()); } catch (final ReflectiveOperationException e) { region = e.toString(); }
                this.getLogger().info("DUNYA duran ada " + i + ": gecerli " + cow.isValid() + ", chunk " + cow.getLocation().getChunk().getLoadLevel() + ", " + cow.getLocation() + ", oyuncular " + Bukkit.getOnlinePlayers().stream().map(p -> p.getName() + " " + p.getWorld().getName() + " " + p.getLocation().toVector().toBlockVector()).toList() + ", " + region);
            }
        }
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
