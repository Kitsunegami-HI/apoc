package dev.apoc.raid.disaster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.raid.ApocRaid;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How much of a disaster's exposure a piece worn on the head or the face keeps out, 0–1: the data map
 * {@code apoc_raid:ash_protection}, {@code {"protection": 0.3}}. A cloth mask a little, a gas mask all of it. What is
 * not in it but in the exposure's protection tag ({@code #apoc_raid:ash_masks}) keeps out all of it, as before.
 */
public record AshProtection(float protection) {
    public static final Codec<AshProtection> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1).fieldOf("protection").forGetter(AshProtection::protection)
    ).apply(i, AshProtection::new));
    public static final DataMapType<Item, AshProtection> TYPE = DataMapType.builder(ApocRaid.id("ash_protection"), Registries.ITEM, CODEC).build();

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterDataMapTypesEvent event) -> event.register(TYPE));
    }

    /**
     * What {@code stack} keeps out of {@code exposure}: its own value where the exposure is graded by these, else all of it
     * if it is in the exposure's protection tag, else nothing.
     */
    public static double of(ItemStack stack, DisasterEffect.Exposure exposure) {
        if (stack.isEmpty()) return 0;
        AshProtection own = exposure.graded() ? stack.getItemHolder().getData(TYPE) : null;
        if (own != null) return own.protection();
        return exposure.protection().map(stack::is).orElse(false) ? 1 : 0;
    }
}
