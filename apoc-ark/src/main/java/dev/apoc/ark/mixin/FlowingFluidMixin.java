package dev.apoc.ark.mixin;

import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Water or lava poured in a free-build zone may not flow onto the ark's hull. On the fluid tick path: outside the
 * ark's dimensions it returns at once.
 */
@Mixin(FlowingFluid.class)
abstract class FlowingFluidMixin {
    @Inject(method = "canSpreadTo", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$protect(BlockGetter getter, BlockPos from, BlockState fromState, Direction direction, BlockPos to,
                                  BlockState toState, FluidState toFluid, Fluid fluid, CallbackInfoReturnable<Boolean> cir) {
        if (getter instanceof Level level && BlockProtection.refusesFlow(level, from, to)) cir.setReturnValue(false);
    }
}
