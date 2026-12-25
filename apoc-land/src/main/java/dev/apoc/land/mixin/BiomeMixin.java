package dev.apoc.land.mixin;

import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
import dev.apoc.land.look.CoverFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The rivers and ponds of the snow country stay open: black water between shelves of ice ({@link dev.apoc.land.look.Look.Shelf}), as the world is made and ever after; and hot springs, wherever they are. */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Unique
    private static final TagKey<Biome> APOC_LAND$OPEN = TagKey.create(Registries.BIOME, ApocLand.id("open_water"));

    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_land$staysOpen(LevelReader level, BlockPos water, boolean mustBeAtEdge, CallbackInfoReturnable<Boolean> result) {
        // The game asks the biome of the block over the water, which on a border may be another one than the water's.
        if (LandConfig.LAND.get() && (level.getBiome(water).is(APOC_LAND$OPEN) || level.getBiome(water.above()).is(APOC_LAND$OPEN) || CoverFeature.hot(level, water))) result.setReturnValue(false);
    }
}
