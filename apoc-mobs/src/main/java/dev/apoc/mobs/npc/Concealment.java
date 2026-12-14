package dev.apoc.mobs.npc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How much a piece worn hides whoever wears it, crouching or keeping still: the data map {@code apoc_mobs:concealment},
 * {@code {"value": 0.8}}. What is worn adds up; noticing them takes {@code 1 +} that times as long ({@link Senses}).
 * Other mods write it for their own things (apoc-guns' ghillie suits).
 */
public record Concealment(float value) {
    public static final Codec<Concealment> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 10).fieldOf("value").forGetter(Concealment::value)
    ).apply(i, Concealment::new));
    public static final DataMapType<Item, Concealment> TYPE = DataMapType.builder(ApocMobs.id("concealment"), Registries.ITEM, CODEC).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(TYPE);
    }

    /** What all that {@code wearer} wears, in vanilla's slots and apoc-gear's, adds up to. */
    public static float of(LivingEntity wearer) {
        float total = 0;
        for (ItemStack worn : wearer.getArmorSlots()) total += of(worn);
        for (ItemStack worn : GearQuery.get().worn(wearer)) total += of(worn);
        return total;
    }

    public static float of(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Concealment own = stack.getItemHolder().getData(TYPE);
        return own == null ? 0 : own.value();
    }
}
