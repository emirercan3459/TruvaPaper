package bench;

import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** -Dbench.items=n: box madeni. Herkeste uzun aciklamali kazma ve zirh, her n tick'te kazmanin cani ve kirilan blok sayaci degisir, 100 tick'te bir gorunusu degisir. */
final class ItemTest {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Material[] TYPES = {Material.DIAMOND_PICKAXE, Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};
    private final TruvaBench plugin;
    private final NamespacedKey broken;
    private int tick;

    ItemTest(final TruvaBench plugin) { this.plugin = plugin; this.broken = new NamespacedKey(plugin, "kirilan"); }

    void start() { Bukkit.getScheduler().runTaskTimer(this.plugin, this::step, 1, Integer.getInteger("bench.items")); }

    private void step() {
        this.tick++;
        for (final Player player : Bukkit.getOnlinePlayers()) {
            if (player.getInventory().getItemInMainHand().isEmpty()) for (int i = 0; i < SLOTS.length; i++) player.getInventory().setItem(SLOTS[i], item(this.plugin, TYPES[i]));
            final ItemStack pick = player.getInventory().getItemInMainHand();
            final ItemMeta meta = pick.getItemMeta();
            ((Damageable) meta).setDamage(this.tick % 1000);
            meta.getPersistentDataContainer().set(this.broken, PersistentDataType.INTEGER, this.tick);
            if (this.tick % 100 == 0) meta.setCustomModelData(this.tick);
            pick.setItemMeta(meta);
            player.getInventory().setItemInMainHand(pick);
        }
    }

    static ItemStack item(final TruvaBench plugin, final Material type) {
        final ItemStack item = new ItemStack(type);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Efsanevi Maden Esyasi"));
        meta.lore(java.util.stream.IntStream.range(0, 12).mapToObj(i -> (Component) Component.text("Buyu " + i + ": seviye " + i * 7 + ", blok kirinca ek kazanc verir").color(net.kyori.adventure.text.format.TextColor.color(0xf3f3a0))).toList());
        for (final Enchantment enchantment : List.of(Enchantment.EFFICIENCY, Enchantment.UNBREAKING, Enchantment.FORTUNE, Enchantment.MENDING)) meta.addEnchant(enchantment, 10, true);
        meta.setCustomModelData(1);
        for (int i = 0; i < 8; i++) meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "veri" + i), PersistentDataType.STRING, new UUID(i, type.ordinal()).toString());
        item.setItemMeta(meta);
        return item;
    }
}
