package dev.apoc.medical.miasma;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.ApocMedical;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/** How long one of an item keeps a purifying lamp burning: the data map {@code apoc_medical:lamp_fuel}, {@code {"seconds": 60}}. */
public record LampFuel(int seconds) {
    public static final Codec<LampFuel> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_INT.fieldOf("seconds").forGetter(LampFuel::seconds)
    ).apply(i, LampFuel::new));
    /** Synced: the client is to know that a click with it does something. */
    public static final DataMapType<Item, LampFuel> TYPE = DataMapType.builder(ApocMedical.id("lamp_fuel"), Registries.ITEM, CODEC).synced(CODEC, true).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(TYPE);
    }
}
