package dev.apoc.facility.mixin;

import dev.apoc.lib.service.DoorJams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A jammed trapdoor or fence gate is not pushed out of what jams it; a door, which breaks when it is pushed, still does. */
@Mixin(PistonBaseBlock.class)
abstract class PistonBaseBlockMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private static void apoc_facility$jammed(BlockState state, Level level, BlockPos pos, Direction way, boolean breaks, Direction facing,
                                             CallbackInfoReturnable<Boolean> cir) {
        if (state.hasProperty(BlockStateProperties.OPEN) && state.getPistonPushReaction() != PushReaction.DESTROY && DoorJams.jammed(level, pos)) cir.setReturnValue(false);
    }
}
