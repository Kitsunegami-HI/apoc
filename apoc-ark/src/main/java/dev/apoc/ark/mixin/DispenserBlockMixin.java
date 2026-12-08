package dev.apoc.ark.mixin;

import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A dispenser outside the ark's hull facing a hull block does nothing (it clicks, as when empty): no bucket poured, no
 * block placed, no flint struck there. Droppers only hand items on and are left alone.
 */
@Mixin(DispenserBlock.class)
abstract class DispenserBlockMixin {
    @Inject(method = "dispenseFrom", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$protect(ServerLevel level, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (BlockProtection.refusesDispense(level, pos, state.getValue(DispenserBlock.FACING))) {
            level.levelEvent(1001, pos, 0);
            ci.cancel();
        }
    }
}
