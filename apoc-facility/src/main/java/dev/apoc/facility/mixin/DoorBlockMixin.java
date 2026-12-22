package dev.apoc.facility.mixin;

import dev.apoc.lib.service.DoorJams;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A jammed door makes no sound of opening. */
@Mixin(DoorBlock.class)
abstract class DoorBlockMixin {
    @Inject(method = "setOpen", at = @At("HEAD"), cancellable = true)
    private void apoc_facility$jammed(@Nullable Entity by, Level level, BlockState state, BlockPos pos, boolean open, CallbackInfo ci) {
        if (DoorJams.jammed(level, pos)) ci.cancel();
    }
}
