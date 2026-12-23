package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Levels;
import dev.apoc.city.lost.Lots;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Direction;
import mcjty.lostcities.worldgen.plan.Staged;
import org.spongepowered.asm.mixin.Mixin;

/** The building picked for a chunk suits its lot, and faces the street; no lot lies far above the next; a street climbs where nothing joins it. */
@Mixin(value = BuildingInfo.class, remap = false)
abstract class BuildingInfoMixin {
    @WrapMethod(method = "computeChunkCharacteristics")
    private static Staged<LostChunkCharacteristics> apoc_city$front(ChunkCoord chunk, IDimensionInfo of, Operation<Staged<LostChunkCharacteristics>> original) {
        Staged<LostChunkCharacteristics> made = original.call(chunk, of);
        if (Hook.CHOICE.on()) Lots.choose(made.value(), chunk, of);
        if (Hook.FRONTS.on()) Fronts.turn(made.value(), chunk, of);
        return made;
    }

    @WrapMethod(method = "computeCityLevel")
    private static int apoc_city$level(ChunkCoord chunk, IDimensionInfo of, Operation<Integer> original) {
        if (!Hook.LEVELS.on() || !of.getProfile().isDefault()) return original.call(chunk, of);
        return Levels.eased((x, z) -> original.call(new ChunkCoord(chunk.dimension(), x, z), of), chunk.chunkX(), chunk.chunkZ());
    }

    /** A street does not climb where another comes in from the side: that one would end at the flank of the steps. */
    @WrapMethod(method = "getStreetSlopeDirection")
    private Direction apoc_city$slope(Operation<Direction> original) {
        Direction up = original.call();
        if (up == null || !Hook.SLOPES.on()) return up;
        BuildingInfo here = (BuildingInfo) (Object) this;
        for (Direction side : Direction.VALUES) {
            BuildingInfo next = side.get(here);
            if (side.getOrientation() != up.getOrientation() && next.cityLevel == here.cityLevel && next.doesRoadExtendTo()) return null;
        }
        return up;
    }
}
