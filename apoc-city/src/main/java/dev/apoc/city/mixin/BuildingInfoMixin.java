package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.city.lost.Climbs;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Land;
import dev.apoc.city.lost.Levels;
import dev.apoc.city.lost.Lots;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Direction;
import mcjty.lostcities.worldgen.plan.Staged;
import org.spongepowered.asm.mixin.Mixin;

/** The building picked for a chunk suits its lot, and faces the street; a lot is as high as that; a street climbs where nothing joins it. */
@Mixin(value = BuildingInfo.class, remap = false)
abstract class BuildingInfoMixin {
    @WrapMethod(method = "computeChunkCharacteristics")
    private static Staged<LostChunkCharacteristics> apoc_city$front(ChunkCoord chunk, IDimensionInfo of, Operation<Staged<LostChunkCharacteristics>> original) {
        Staged<LostChunkCharacteristics> made = original.call(chunk, of);
        if (Hook.LEVELS.on() && of.getProfile().isDefault()) Levels.level(made.value(), chunk, of);
        if (Hook.CHOICE.on()) Lots.choose(made.value(), chunk, of);
        if (Hook.FRONTS.on()) Fronts.turn(made.value(), chunk, of);
        return made;
    }

    @WrapMethod(method = "computeCityLevel")
    private static int apoc_city$level(ChunkCoord chunk, IDimensionInfo of, Operation<Integer> original) {
        // The map shown as a world is made keeps nothing, and wants no levels.
        if (!Hook.LEVELS.on() || !of.getProfile().isDefault() || !(of instanceof Land.Keeper keeper)) return original.call(chunk, of);
        return Levels.of(of, keeper.apoc_city$land(), (x, z) -> original.call(new ChunkCoord(chunk.dimension(), x, z), of), chunk.chunkX(), chunk.chunkZ());
    }

    /**
     * A street climbs to the next level all along a lot wherever it can: it leads on at both ends, and no other comes in from
     * the side, which would end at the flank of the steps. The Lost Cities wants two lots of level road before and after.
     */
    @WrapMethod(method = "getStreetSlopeDirection")
    private Direction apoc_city$slope(Operation<Direction> original) {
        return Hook.SLOPES.on() ? Climbs.slope((BuildingInfo) (Object) this) : original.call();
    }

    /** Where it cannot, there are steps up the wall. The Lost Cities leaves them out where others are near, and has some lead up to somebody's yard. */
    @WrapMethod(method = "getActualStairDirection")
    private Direction apoc_city$steps(Operation<Direction> original) {
        return Hook.SLOPES.on() ? Climbs.steps((BuildingInfo) (Object) this) : original.call();
    }

    /** Nothing of a house hangs over a street that is not at its door. */
    @WrapMethod(method = "hasFrontPartFrom")
    private boolean apoc_city$level(BuildingInfo beside, Operation<Boolean> original) {
        return original.call(beside) && (!Hook.FRONTAGE.on() || beside.cityLevel == ((BuildingInfo) (Object) this).cityLevel);
    }
}
