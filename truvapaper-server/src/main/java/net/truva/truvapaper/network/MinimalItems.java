package net.truva.truvapaper.network;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.truva.truvapaper.util.Verify;

/**
 * Players see the hands and the armor of others, but not the lore, durability or plugin data of these items. Still every change of
 * them, such as one point of damage or a counter of a plugin, sends the whole item to everybody around. This leaves only what
 * can be seen, and lets the server send nothing if that did not change. The own inventory of a player is not touched.
 */
public final class MinimalItems {

    public static final boolean ENABLED = Boolean.getBoolean("truvapaper.minimalItems");
    /** -Dtruvapaper.minimalItems.verify=true checks that nothing that has to be kept is lost. */
    private static final Verify VERIFY = Boolean.getBoolean("truvapaper.minimalItems.verify") ? new Verify("minimal items") : null;

    private static final Set<DataComponentType<?>> KEEP = new HashSet<>();
    /** Keys inside custom_data, from entries such as custom_data/itemsadder. */
    private static final Set<String> KEEP_DATA = new HashSet<>();
    private static final boolean KEEP_COUNT;

    static {
        boolean count = false;
        for (final String entry : System.getProperty("truvapaper.minimalItems.keep", MinimalItemsStandard.KEEP).split("[,\\s]+")) {
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.equalsIgnoreCase("count")) {
                count = true;
                continue;
            }
            if (entry.startsWith("custom_data/")) {
                KEEP_DATA.add(entry.substring("custom_data/".length()));
                continue;
            }
            final Identifier id = Identifier.tryParse(entry);
            final DataComponentType<?> type = id == null ? null : BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
            if (type == null) {
                System.err.println("[TruvaPaper] UYARI: minimalItems.keep: bilinmeyen parca '" + entry + "'");
            } else {
                KEEP.add(type);
            }
        }
        KEEP_COUNT = count;
    }

    private MinimalItems() {}

    /** A copy with only what other players need. */
    public static ItemStack of(final ItemStack item) {
        if (item.isEmpty()) {
            return ItemStack.EMPTY;
        }
        final DataComponentPatch all = item.getComponentsPatch();
        final DataComponentPatch kept = all.isEmpty() ? all : all.forget(type -> !KEEP.contains(type));
        final ItemStack result = new ItemStack(item.typeHolder(), KEEP_COUNT ? item.getCount() : 1, kept);
        if (!KEEP_DATA.isEmpty() && !KEEP.contains(DataComponents.CUSTOM_DATA)) {
            keepData(item, result);
        }
        // Enchantments are not sent, their shine is
        if (item.hasFoil() != result.hasFoil()) {
            result.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, item.hasFoil());
        }
        if (VERIFY != null) {
            boolean same = item.getItem() == result.getItem() && item.hasFoil() == result.hasFoil();
            for (final DataComponentType<?> type : KEEP) {
                same &= type == DataComponents.ENCHANTMENT_GLINT_OVERRIDE || java.util.Objects.equals(item.get(type), result.get(type));
            }
            VERIFY.check(same, item);
        }
        return result;
    }

    private static void keepData(final ItemStack item, final ItemStack result) {
        final CustomData data = item.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return;
        }
        final CompoundTag from = data.getUnsafe();
        final CompoundTag to = new CompoundTag();
        for (final String key : KEEP_DATA) {
            final Tag value = from.get(key);
            if (value != null) {
                to.put(key, value.copy());
            }
        }
        if (!to.isEmpty()) {
            result.set(DataComponents.CUSTOM_DATA, CustomData.of(to));
        }
    }
}
