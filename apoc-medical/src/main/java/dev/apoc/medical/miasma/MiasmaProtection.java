package dev.apoc.medical.miasma;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.ApocMedical;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How much of the miasma breathed a piece worn on the head or the face keeps out, 0–1: the data map
 * {@code apoc_medical:miasma_protection}, {@code {"protection": 1.0, "filter": true}}. With a filter, its durability is
 * the filter: each point keeps out a point of dose, and once it is all spent the piece keeps out nothing until the
 * filter is changed (apoc-gear's filters) or it is mended.
 */
public record MiasmaProtection(float protection, boolean filter) {
    public static final Codec<MiasmaProtection> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1).fieldOf("protection").forGetter(MiasmaProtection::protection),
            Codec.BOOL.optionalFieldOf("filter", false).forGetter(MiasmaProtection::filter)
    ).apply(i, MiasmaProtection::new));
    public static final DataMapType<Item, MiasmaProtection> TYPE = DataMapType.builder(ApocMedical.id("miasma_protection"), Registries.ITEM, CODEC).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(TYPE);
    }

    /** What {@code stack} keeps out now: its protection, none if it has none or its filter is spent. */
    public static float now(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        MiasmaProtection own = stack.getItemHolder().getData(TYPE);
        if (own == null || own.filter() && spent(stack)) return 0;
        return own.protection();
    }

    /** Whether {@code stack} has a filter, its durability, and it is all spent. */
    public static boolean spent(ItemStack stack) {
        return stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage();
    }

    /** Spends {@code amount} of {@code stack}'s filter, if it has one: whole points of durability, what is left over a point by chance. */
    public static void spend(ItemStack stack, float amount, RandomSource random) {
        MiasmaProtection own = stack.getItemHolder().getData(TYPE);
        if (own == null || !own.filter() || !stack.isDamageableItem() || !(amount > 0)) return;
        int points = (int) amount;
        if (random.nextFloat() < amount - points) points++;
        if (points > 0) stack.setDamageValue(Math.min(stack.getMaxDamage(), stack.getDamageValue() + points));
    }
}
