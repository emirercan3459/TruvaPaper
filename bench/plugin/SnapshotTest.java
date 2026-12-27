package bench;

import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.Hopper;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** getState() gercek bir kopya mi: icerik ayni, kopya ile blok birbirinden bagimsiz, update() yaziyor. */
final class SnapshotTest {
    private static final Material[] TYPES = {Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL, Material.HOPPER, Material.DISPENSER, Material.DROPPER, Material.SHULKER_BOX, Material.FURNACE};
    private final JavaPlugin plugin;
    private final Random random = new Random(7);
    private final NamespacedKey key;
    private int checks, errors;

    SnapshotTest(final JavaPlugin plugin) { this.plugin = plugin; this.key = new NamespacedKey(plugin, "deneme"); }

    void start() {
        Bukkit.getScheduler().runTaskTimer(this.plugin, () -> { for (int i = 0; i < 8; i++) this.once(); }, 100, 1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true).println("KOPYA TESTI: kontrol " + this.checks + ", hata " + this.errors)));
    }

    private ItemStack item() {
        final ItemStack item = switch (this.random.nextInt(6)) {
            case 0 -> new ItemStack(Material.STONE, 1 + this.random.nextInt(64));
            case 1 -> { final ItemStack sword = new ItemStack(Material.DIAMOND_SWORD); sword.addUnsafeEnchantment(Enchantment.SHARPNESS, 7); sword.editMeta(Damageable.class, m -> m.setDamage(5)); yield sword; }
            case 2 -> { final ItemStack named = new ItemStack(Material.PAPER, 3); named.editMeta(m -> { m.setDisplayName("\u00a7aBilet"); m.setLore(List.of("bir", "iki")); m.getPersistentDataContainer().set(this.key, PersistentDataType.INTEGER, 9); }); yield named; }
            case 3 -> { final ItemStack box = new ItemStack(Material.SHULKER_BOX); box.editMeta(BlockStateMeta.class, m -> { final Container inner = (Container) m.getBlockState(); inner.getInventory().addItem(new ItemStack(Material.DIAMOND, 5)); m.setBlockState(inner); }); yield box; }
            default -> null;
        };
        return item;
    }

    private void once() {
        final Block block = Bukkit.getWorlds().get(0).getBlockAt(this.random.nextInt(8), 200, this.random.nextInt(8));
        block.setType(Material.AIR); // ayni tur blokta eski veri kalirdi
        block.setType(TYPES[this.random.nextInt(TYPES.length)]);
        final Container live = (Container) block.getState(false);
        final Inventory inventory = live.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, this.item());
        if (this.random.nextInt(3) == 0) live.setCustomName("\u00a7cOzel sandik");
        if (this.random.nextInt(3) == 0) live.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, "veri");
        if (this.random.nextInt(8) == 0) live.setLock("anahtar");
        if (live instanceof Hopper hopper) hopper.setTransferCooldown(this.random.nextInt(8));

        final ItemStack[] before = this.copy(inventory);
        final Container copy = (Container) block.getState();
        this.check("icerik", java.util.Arrays.equals(before, copy.getSnapshotInventory().getContents()));
        this.check("ad", java.util.Objects.equals(live.getCustomName(), copy.getCustomName()) && live.isLocked() == copy.isLocked());
        this.check("veri", java.util.Objects.equals(live.getPersistentDataContainer().get(this.key, PersistentDataType.STRING), copy.getPersistentDataContainer().get(this.key, PersistentDataType.STRING)));
        // Kopyayi degistir: blok ayni kalmali
        copy.getSnapshotInventory().setItem(1, new ItemStack(Material.EMERALD, 7));
        final ItemStack first = copy.getSnapshotInventory().getItem(0);
        if (first != null) first.setAmount(first.getAmount() == 1 ? 2 : 1);
        copy.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, "yeni");
        copy.setCustomName("Yeni");
        final ItemStack[] now = this.copy(inventory);
        for (int i = 0; i < before.length; i++) if (!java.util.Objects.equals(before[i], now[i])) { this.check("blok esyasi kopyadan etkilendi " + block.getType() + " " + i + ": " + before[i] + " -> " + now[i], false); break; }
        this.check("blok adi kopyadan etkilendi " + block.getType(), !"Yeni".equals(live.getCustomName()));
        this.check("blok verisi kopyadan etkilendi " + block.getType(), !"yeni".equals(live.getPersistentDataContainer().get(this.key, PersistentDataType.STRING)));
        // Blogu degistir: kopya ayni kalmali
        final ItemStack[] snapshot = this.copy(copy.getSnapshotInventory());
        inventory.setItem(0, new ItemStack(Material.DIRT, 11));
        final ItemStack second = inventory.getItem(2);
        if (second != null) second.setAmount(second.getAmount() == 1 ? 2 : 1);
        this.check("kopya bloktan etkilendi", java.util.Arrays.equals(snapshot, this.copy(copy.getSnapshotInventory())));
        // update() kopyayi bloga yazar
        this.check("update", copy.update(true, false) && java.util.Arrays.equals(snapshot, this.copy(((Container) block.getState(false)).getInventory()))
            && "Yeni".equals(((Container) block.getState(false)).getCustomName()));
        ((Container) block.getState(false)).getInventory().clear();
    }

    private ItemStack[] copy(final Inventory inventory) {
        return java.util.Arrays.stream(inventory.getContents()).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
    }

    private void check(final String what, final boolean ok) {
        this.checks++;
        if (!ok && this.errors++ < 5) this.plugin.getLogger().severe("KOPYA HATASI: " + what + " ERROR");
    }
}
