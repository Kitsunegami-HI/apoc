package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Wayside;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.gen.Scattered;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.regassets.data.ScatteredSettings;
import org.spongepowered.asm.mixin.Mixin;

/** The lone buildings between the towns stand on no other structure and not where the ark's camp is set up. */
@Mixin(value = Scattered.class, remap = false)
abstract class ScatteredMixin {
    @WrapMethod(method = "generateScattered")
    private static void apoc_city$apart(LostCityTerrainFeature feature, BuildingInfo info, ScatteredSettings settings, Operation<Void> original) {
        if (!Hook.WAYSIDE.on() || Wayside.free(feature.provider.getWorld(), info.coord)) original.call(feature, info, settings);
    }
}
