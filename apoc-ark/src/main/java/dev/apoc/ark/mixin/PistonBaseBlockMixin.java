package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A piston outside the ark's hull may not push or pull a hull block, push a block onto the hull, or break one there.
 * Decided on the very blocks vanilla is about to move: NeoForge's piston event resolves before a retracting piston's
 * head is gone, so it cannot see what a sticky piston pulls. Refused, the piston moves nothing: an extending one stays
 * put, a retracting one comes back without what it would have pulled.
 */
@Mixin(PistonBaseBlock.class)
abstract class PistonBaseBlockMixin {
    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;resolve()Z"))
    private boolean apoc_ark$protect(PistonStructureResolver moves, Operation<Boolean> original,
                                     Level level, BlockPos pos, Direction facing, boolean extending) {
        return original.call(moves) && !BlockProtection.refusesPistonMove(level, pos, facing, extending, moves);
    }
}
