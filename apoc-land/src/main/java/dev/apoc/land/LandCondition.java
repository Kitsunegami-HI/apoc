package dev.apoc.land;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * Whether the land is ours ({@link LandConfig#LAND}): {@code {"type": "apoc_land:land"}} among the {@code
 * neoforge:conditions} of data that speaks of it to other mods, which must not when it is the game's own.
 */
public record LandCondition() implements ICondition {
    public static final MapCodec<LandCondition> CODEC = MapCodec.unit(LandCondition::new);

    @Override
    public boolean test(IContext context) {
        return LandConfig.LAND.get();
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }
}
