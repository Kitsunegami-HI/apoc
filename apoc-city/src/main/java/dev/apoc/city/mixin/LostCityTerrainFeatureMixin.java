package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.city.lost.Frontage;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Lines;
import dev.apoc.city.town.Houses;
import javax.annotation.Nullable;
import mcjty.lostcities.worldgen.ChunkDriver;
import mcjty.lostcities.worldgen.ChunkHeightmap;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Direction;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import mcjty.lostcities.worldgen.lost.cityassets.IBuildingPart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** An open lot may bring its own ground: its part, marked {@code ground}, starts a layer lower than The Lost Cities sets it. */
@Mixin(value = LostCityTerrainFeature.class, remap = false)
abstract class LostCityTerrainFeatureMixin {
    /** Whether the piece of road laid last wants nothing set up beside it: a gantry or a footbridge stands there. */
    @Unique
    private static final ThreadLocal<Boolean> apoc_city$bare = ThreadLocal.withInitial(() -> false);

    @WrapOperation(method = "generateStreet", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/LostCityTerrainFeature;generatePart(Lmcjty/lostcities/worldgen/lost/BuildingInfo;Lmcjty/lostcities/worldgen/lost/cityassets/IBuildingPart;Lmcjty/lostcities/worldgen/lost/Transform;IIILmcjty/lostcities/worldgen/LostCityTerrainFeature$HardAirSetting;)I"))
    private int apoc_city$ground(LostCityTerrainFeature feature, BuildingInfo info, IBuildingPart part, Transform turn, int x, int y, int z,
                                 LostCityTerrainFeature.HardAirSetting air, Operation<Integer> original) {
        return original.call(feature, info, part, turn, x, Hook.LOTS.on() && part.getMetaBoolean("ground") ? y - 1 : y, z, air);
    }

    /** What stands before a house is made for that house; and there is something before all else a street has beside it. */
    @WrapMethod(method = "generateFrontPart")
    private int apoc_city$frontage(BuildingInfo street, int height, BuildingInfo beside, Transform turn, Operation<Integer> original) {
        if (!Hook.FRONTAGE.on()) return original.call(street, height, beside, turn);
        if (!street.doesRoadExtendTo()) {
            int top = original.call(street, height, beside, turn);
            apoc_city$before(street, height, Frontage.wall(street, beside), turn);
            return top;
        }
        boolean bare = apoc_city$bare.get(), last = turn == Transform.ROTATE_270;
        if (last) apoc_city$bare.set(false);
        if (bare) return height;
        apoc_city$before(street, height, Frontage.wall(street, beside), turn);
        apoc_city$before(street, height, Frontage.of(street, beside), turn);
        if (last) {
            apoc_city$before(street, height, Frontage.corner(street, Direction.XMIN, Direction.ZMIN), Transform.ROTATE_NONE);
            apoc_city$before(street, height, Frontage.corner(street, Direction.ZMIN, Direction.XMAX), Transform.ROTATE_90);
            apoc_city$before(street, height, Frontage.corner(street, Direction.XMAX, Direction.ZMAX), Transform.ROTATE_180);
            apoc_city$before(street, height, Frontage.corner(street, Direction.ZMAX, Direction.XMIN), Transform.ROTATE_270);
        }
        return height;
    }

    @Unique
    private void apoc_city$before(BuildingInfo street, int height, @Nullable BuildingPart part, Transform turn) {
        // Its lowest layer is the ground, one under where The Lost Cities begins.
        if (part != null) ((LostCityTerrainFeature) (Object) this).generatePart(street, part, turn, 0, height - 1, 0, LostCityTerrainFeature.HardAirSetting.AIR);
    }

    /** The wires over a joining of streets, or over one that climbs, are not turned with it. */
    @WrapOperation(method = {"generateNormalStreetSection", "generateStreetSlopeSection", "generateMinorStreetConnector"}, at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/LostCityTerrainFeature;generatePart(Lmcjty/lostcities/worldgen/lost/BuildingInfo;Lmcjty/lostcities/worldgen/lost/cityassets/IBuildingPart;Lmcjty/lostcities/worldgen/lost/Transform;IIILmcjty/lostcities/worldgen/LostCityTerrainFeature$HardAirSetting;)I"))
    private int apoc_city$lines(LostCityTerrainFeature feature, BuildingInfo info, IBuildingPart part, Transform turn, int x, int y, int z,
                                LostCityTerrainFeature.HardAirSetting air, Operation<Integer> original) {
        int top = original.call(feature, info, part, turn, x, y, z, air);
        if (part.getMetaBoolean("bare")) apoc_city$bare.set(true);
        IBuildingPart lines = Hook.LINES.on() ? Lines.of(info, part, turn) : null;
        if (lines != null) original.call(feature, info, lines, Transform.ROTATE_NONE, x, y, z, air);
        return top;
    }

    /** The balustrade along the edge of a street or an open lot does not go through what stands there: half a drink machine would be left. */
    @WrapOperation(method = "generateBorder", at = @At(value = "INVOKE", target =
            "Lmcjty/lostcities/worldgen/ChunkDriver;block(Lnet/minecraft/world/level/block/state/BlockState;)Lmcjty/lostcities/worldgen/ChunkDriver;"))
    private ChunkDriver apoc_city$edge(ChunkDriver driver, BlockState wall, Operation<ChunkDriver> original) {
        return Hook.LOTS.on() && !driver.getBlock().isAir() ? driver : original.call(driver, wall);
    }

    /** The chunk keeps which building stands on it. */
    @WrapMethod(method = "doCityChunk")
    private void apoc_city$house(BuildingInfo info, ChunkHeightmap heights, ChunkAccess chunk, Operation<Void> original) {
        original.call(info, heights, chunk);
        if (Hook.HOUSES.on()) Houses.built(chunk, info);
    }
}
