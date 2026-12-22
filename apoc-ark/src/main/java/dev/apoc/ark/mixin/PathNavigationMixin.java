package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.apoc.ark.ferry.FerryWays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** How high the next step is, on a ferry: vanilla, seeing no block there, takes it for a whole one, and has them jump. */
@Mixin(PathNavigation.class)
abstract class PathNavigationMixin {
    @Shadow
    @Final
    protected Level level;

    @ModifyReturnValue(method = "getGroundY", at = @At("RETURN"))
    private double apoc_ark$ferryStep(double y, Vec3 to) {
        double floor = FerryWays.floor(FerryWays.in(level), BlockPos.containing(to));
        return Double.isNaN(floor) ? y : floor;
    }
}
