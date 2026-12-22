package dev.apoc.anomaly.mixin;

import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.field.About;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Those who know an anomaly when they see one ({@code #apoc_anomaly:wary}: companions) walk round it; the rest walk in. */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin extends NodeEvaluator {
    @Inject(method = "getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;", at = @At("RETURN"), cancellable = true)
    private void apoc_anomaly$wary(PathfindingContext context, int x, int y, int z, CallbackInfoReturnable<PathType> cir) {
        if (mob != null && cir.getReturnValue() != PathType.BLOCKED && !About.in(mob.level()).isEmpty() && AnomalyTags.wary(mob)
                && About.harmful(mob.level(), new BlockPos(x, y, z), mob)) cir.setReturnValue(PathType.BLOCKED);
    }
}
