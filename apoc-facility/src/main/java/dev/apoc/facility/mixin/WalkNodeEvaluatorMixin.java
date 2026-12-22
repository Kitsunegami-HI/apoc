package dev.apoc.facility.mixin;

import dev.apoc.facility.jam.Jams;
import dev.apoc.lib.service.DoorJams;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A shut door that is jammed is as good as an iron one to those who would open it: they look for another way. */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin extends NodeEvaluator {
    @Inject(method = "getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;", at = @At("RETURN"), cancellable = true)
    private void apoc_facility$jammed(PathfindingContext context, int x, int y, int z, CallbackInfoReturnable<PathType> cir) {
        if (cir.getReturnValue() == PathType.DOOR_WOOD_CLOSED && mob != null && !mob.getType().is(Jams.BREAKS_DOORS)
                && DoorJams.jammed(mob.level(), new BlockPos(x, y, z))) {
            cir.setReturnValue(PathType.DOOR_IRON_CLOSED);
        }
    }
}
