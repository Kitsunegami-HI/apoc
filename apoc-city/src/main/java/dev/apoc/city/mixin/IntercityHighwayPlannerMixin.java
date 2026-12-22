package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.KeepOff;
import mcjty.lostcities.worldgen.highway.IntercityHighwayPlanner;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** A highway runs along the row and the column of a hub: hubs go on those that cross no middle of a region. */
@Mixin(value = IntercityHighwayPlanner.class, remap = false)
abstract class IntercityHighwayPlannerMixin {
    @Shadow @Final private long seed;

    @WrapMethod(method = "moveHubXOffRailwayCorridor")
    private int apoc_city$keepOffX(int x, int local, int cell, Operation<Integer> original) {
        int moved = original.call(x, local, cell);
        return Hook.KEEP_OFF.on() ? KeepOff.road(seed, moved, local + moved - x, cell, true) : moved;
    }

    @WrapMethod(method = "moveHubZOffRailwayCorridor")
    private int apoc_city$keepOffZ(int z, int local, int cell, Operation<Integer> original) {
        int moved = original.call(z, local, cell);
        return Hook.KEEP_OFF.on() ? KeepOff.road(seed, moved, local + moved - z, cell, false) : moved;
    }
}
