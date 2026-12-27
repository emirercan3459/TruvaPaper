package net.truva.truvapaper.network;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.truva.truvapaper.util.Flags;

/** Only for -Dtruvapaper.sameAttributes.verify=true: remembers what every viewer of an entity was told and compares it with the truth. */
public final class AttributeLedger {

    private record Told(double base, Set<AttributeModifier> modifiers) {
        static Told of(final AttributeInstance instance) {
            return new Told(instance.getBaseValue(), new HashSet<>(instance.getModifiers()));
        }
    }

    private final Map<UUID, Map<Holder<Attribute>, Told>> viewers = new HashMap<>();

    public void paired(final ServerPlayer viewer, final Collection<AttributeInstance> attributes) {
        final Map<Holder<Attribute>, Told> told = new HashMap<>();
        attributes.forEach(instance -> told.put(instance.getAttribute(), Told.of(instance)));
        this.viewers.put(viewer.getUUID(), told);
    }

    public void sent(final LivingEntity entity, final Collection<AttributeInstance> attributes) {
        for (final ServerPlayerConnection viewer : entity.moonrise$getTrackedEntity().seenBy) {
            final Map<Holder<Attribute>, Told> told = this.viewers.computeIfAbsent(viewer.getPlayer().getUUID(), id -> new HashMap<>());
            attributes.forEach(instance -> told.put(instance.getAttribute(), Told.of(instance)));
        }
    }

    public void check(final LivingEntity entity) {
        if (entity.moonrise$getTrackedEntity() == null) {
            return;
        }
        for (final ServerPlayerConnection viewer : entity.moonrise$getTrackedEntity().seenBy) {
            final Map<Holder<Attribute>, Told> told = this.viewers.get(viewer.getPlayer().getUUID());
            if (told == null) {
                continue;
            }
            for (final AttributeInstance instance : entity.getAttributes().getSyncableAttributes()) {
                final Told known = told.get(instance.getAttribute());
                if (known != null && instance.getAttribute() != Attributes.MAX_HEALTH) {
                    Flags.SAME_ATTRIBUTES_VERIFY.check(known.equals(Told.of(instance)), instance.getAttribute());
                }
            }
        }
    }
}
