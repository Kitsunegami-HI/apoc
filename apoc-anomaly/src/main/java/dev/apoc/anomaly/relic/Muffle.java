package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Whom it works on hears all there is as through a wall: so much is left of it, and less of what is high. Heard on their own client. */
public record Muffle(float left) implements RelicEffect {
    public static final MapCodec<Muffle> TYPE = Codec.floatRange(0, 1).fieldOf("left").xmap(Muffle::new, Muffle::left);

    @Override
    public MapCodec<Muffle> codec() {
        return TYPE;
    }

    @Override
    public void begin(LivingEntity who, ResourceLocation name) {
        who.setData(Shown.MUFFLED, left);
    }

    @Override
    public void end(LivingEntity who, ResourceLocation name) {
        who.removeData(Shown.MUFFLED);
    }
}
