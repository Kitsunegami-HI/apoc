package dev.apoc.land.mixin;

import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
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

/** The rivers and ponds of the snow country stay open: black water between shelves of ice ({@link dev.apoc.land.look.Look.Shelf}), as the world is made and ever after. */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Unique
    private static final TagKey<Biome> APOC_LAND$OPEN = TagKey.create(Registries.BIOME, ApocLand.id("open_water"));

    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_land$staysOpen(LevelReader level, BlockPos water, boolean mustBeAtEdge, CallbackInfoReturnable<Boolean> result) {
        if (LandConfig.LAND.get() && level.getBiome(water).is(APOC_LAND$OPEN)) result.setReturnValue(false);
    }
}
