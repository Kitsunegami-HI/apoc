package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Lots;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.plan.Staged;
import org.spongepowered.asm.mixin.Mixin;

/** The building picked for a chunk suits its lot, and faces the street. */
@Mixin(value = BuildingInfo.class, remap = false)
abstract class BuildingInfoMixin {
    @WrapMethod(method = "computeChunkCharacteristics")
    private static Staged<LostChunkCharacteristics> apoc_city$front(ChunkCoord chunk, IDimensionInfo of, Operation<Staged<LostChunkCharacteristics>> original) {
        Staged<LostChunkCharacteristics> made = original.call(chunk, of);
        if (Hook.CHOICE.on()) Lots.choose(made.value(), chunk, of);
        if (Hook.FRONTS.on()) Fronts.turn(made.value(), chunk, of);
        return made;
    }
}
