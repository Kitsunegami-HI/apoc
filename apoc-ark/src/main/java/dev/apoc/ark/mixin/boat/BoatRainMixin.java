package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.boat.Carrying;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Rain stops at a boat's roof: seen, splashing and heard. Optional ({@code require = 0}): if another mod draws the rain, it falls through. */
@Mixin(LevelRenderer.class)
abstract class BoatRainMixin {
    @WrapOperation(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"), require = 0)
    private int apoc_ark$stopRain(Level level, Heightmap.Types type, int x, int z, Operation<Integer> height) {
        return Math.max(height.call(level, type, x, z), Carrying.roof(level, x, z));
    }

    /** Under a roof: nowhere. On the roof would do no better, for drops fall through what is no block. */
    @WrapOperation(method = "tickRain", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/world/level/LevelReader;getHeightmapPos(Lnet/minecraft/world/level/levelgen/Heightmap$Types;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;"), require = 0)
    private BlockPos apoc_ark$stopSplashes(LevelReader level, Heightmap.Types type, BlockPos pos, Operation<BlockPos> height) {
        BlockPos at = height.call(level, type, pos);
        return Carrying.roof((Level) level, pos.getX(), pos.getZ()) > at.getY() ? at.atY(level.getMinBuildHeight()) : at;
    }
}
