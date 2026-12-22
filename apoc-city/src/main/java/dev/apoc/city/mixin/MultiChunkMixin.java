package dev.apoc.city.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.Seeds;
import java.util.Random;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.MultiChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Where the buildings of more than one chunk lie follows the world's seed. */
@Mixin(value = MultiChunk.class, remap = false)
abstract class MultiChunkMixin {
    @Shadow @Final private ChunkCoord mc;
    @Unique private boolean apoc_city$seeded;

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
}
