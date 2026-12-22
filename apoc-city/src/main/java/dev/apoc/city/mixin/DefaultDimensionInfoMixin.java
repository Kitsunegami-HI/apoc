package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.KeepOff;
import dev.apoc.city.lost.Land;
import mcjty.lostcities.worldgen.DefaultDimensionInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** A level's things keep which of it is town, and its highways do not lead to where no town may be. */
@Mixin(value = DefaultDimensionInfo.class, remap = false)
abstract class DefaultDimensionInfoMixin implements Land.Keeper {
    @Shadow @Final private long seed;
    @Unique private final Land apoc_city$land = new Land();

    @Override
    public Land apoc_city$land() {
        return apoc_city$land;
    }

    @WrapMethod(method = "applyHighwayCityConstraints")
    private float apoc_city$keepOff(int x, int z, float potential, Operation<Float> original) {
        return Hook.KEEP_OFF.on() && KeepOff.here(seed, x, z) ? 0 : original.call(x, z, potential);
    }
}
