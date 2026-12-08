package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.ship.ArkDimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fire on the ark does not spread: it burns nothing away, lights nothing around it, and goes out by itself once it is
 * old. Turning off {@code doFireTick} instead would apply to every dimension and leave
 * fire burning forever. Fire on an infiniburn block (netherrack) keeps burning, as anywhere.
 */
@Mixin(FireBlock.class)
abstract class FireBlockMixin {
    /** No burning the blocks around it away. */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FireBlock;checkBurnOut(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ILnet/minecraft/util/RandomSource;ILnet/minecraft/core/Direction;)V"))
    private void apoc_ark$noBurnOut(FireBlock fire, Level level, BlockPos pos, int chance, RandomSource random, int age, Direction face, Operation<Void> original) {
        if (!ArkDimension.isArk(level)) original.call(fire, level, pos, chance, random, age, face);
    }

    /** No new fire around it. */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FireBlock;getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I"))
    private int apoc_ark$noSpread(FireBlock fire, LevelReader level, BlockPos pos, Operation<Integer> original) {
        return level instanceof Level l && ArkDimension.isArk(l) ? 0 : original.call(fire, level, pos);
    }

    /**
     * Old fire goes out. Vanilla keeps fire at its full age going while the block under it can burn, since that block
     * burns away before long; here nothing burns away, so the fire would never end.
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FireBlock;canCatchFire(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private boolean apoc_ark$burnsOut(FireBlock fire, BlockGetter level, BlockPos pos, Direction face, Operation<Boolean> original) {
        return !(level instanceof Level l && ArkDimension.isArk(l)) && original.call(fire, level, pos, face);
    }
}
