package dev.apoc.facility.mixin;

import dev.apoc.lib.service.DoorJams;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Redstone does nothing to a jammed door, and makes no sound of it either; the door asks again once it moves. */
@Mixin({DoorBlock.class, TrapDoorBlock.class, FenceGateBlock.class})
abstract class RedstoneDoorMixin {
    @Inject(method = "neighborChanged", at = @At("HEAD"), cancellable = true)
    private void apoc_facility$jammed(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moved, CallbackInfo ci) {
        if (DoorJams.jammed(level, pos)) ci.cancel();
    }
}
