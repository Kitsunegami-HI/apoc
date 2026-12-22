package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.ferry.FerryWays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** How high a ferry's floor and steps are, to those who find their way over them ({@link FerryWays}). */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin extends NodeEvaluator {
    @ModifyReturnValue(method = "getFloorLevel(Lnet/minecraft/core/BlockPos;)D", at = @At("RETURN"))
    private double apoc_ark$ferryFloor(double level, BlockPos feet) {
        double floor = FerryWays.floor(((FerryWays.Aware) currentContext).apoc_ark$ferries(), feet);
        return Double.isNaN(floor) ? level : floor;
    }
}
