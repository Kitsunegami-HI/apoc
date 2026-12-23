package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Lots;
import dev.apoc.city.lost.Seeds;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.MultiChunk;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import mcjty.lostcities.worldgen.lost.cityassets.MultiBuilding;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Where the buildings of more than one chunk lie follows the world's seed, and they stand by a road. */
@Mixin(value = MultiChunk.class, remap = false)
abstract class MultiChunkMixin {
    @Shadow @Final private ChunkCoord mc;
    @Unique private boolean apoc_city$seeded;
    /** Those laid so far. */
    @Unique private final List<String> apoc_city$laid = new ArrayList<>();

    @WrapOperation(method = "calculateBuildings", at = @At(value = "NEW", target = "(J)Ljava/util/Random;"))
    private Random apoc_city$dice(long chunks, Operation<Random> original, IDimensionInfo of) {
        apoc_city$seeded = true;
        return Hook.SEED.on() ? Seeds.buildings(of.getSeed(), mc.chunkX(), mc.chunkZ()) : original.call(chunks);
    }

    /** The dice are thrown in the middle of the method, where they can be missed though the method is there. */
    @WrapMethod(method = "calculateBuildings")
    private MultiChunk apoc_city$check(IDimensionInfo of, Operation<MultiChunk> original) {
        MultiChunk laid = original.call(of);
        if (!apoc_city$seeded) Hook.SEED.missed("where the buildings of several chunks lie does not follow the world's seed");
        return laid;
    }

    @WrapMethod(method = "canPlaceBuilding")
    private boolean apoc_city$suits(ChunkCoord corner, IDimensionInfo of, LostCityProfile profile, CityStyle style, MultiBuilding building, int level, int cellars, int x, int z, Operation<Boolean> original) {
        if (!original.call(corner, of, profile, style, building, level, cellars, x, z)) return false;
        if (!Hook.CHOICE.on()) return true;
        if (!Lots.suits(of, building, corner.chunkX() + x, corner.chunkZ() + z, apoc_city$laid)) return false;
        apoc_city$laid.add(building.getName());
        return true;
    }
}
