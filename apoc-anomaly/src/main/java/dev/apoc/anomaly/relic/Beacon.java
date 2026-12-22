package dev.apoc.anomaly.relic;

import com.mojang.serialization.MapCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Whom it works on shows like a lamp to goggles and thermal imagers, and to those alone; drawn on the clients of whoever looks. */
public record Beacon() implements RelicEffect {
    public static final MapCodec<Beacon> TYPE = MapCodec.unit(new Beacon());

    @Override
    public MapCodec<Beacon> codec() {
        return TYPE;
    }

    @Override
    public void begin(LivingEntity who, ResourceLocation name) {
        who.setData(Shown.BEACON, true);
    }

    @Override
    public void end(LivingEntity who, ResourceLocation name) {
        who.removeData(Shown.BEACON);
    }
}
