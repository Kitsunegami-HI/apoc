package dev.apoc.ark.mixin;

import dev.apoc.ark.ferry.FerryWays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The way to somewhere in a ferry goes onto its floor: vanilla, seeing no block there, would have it end on the pad under it. */
@Mixin(GroundPathNavigation.class)
abstract class GroundPathNavigationMixin extends PathNavigation {
    private GroundPathNavigationMixin(Mob mob, Level level) {
        super(mob, level);
    }

    @Inject(method = "createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$intoFerry(BlockPos to, int accuracy, CallbackInfoReturnable<Path> cir) {
        BlockPos standing = FerryWays.standing(FerryWays.in(level), to);
        if (standing != null) cir.setReturnValue(super.createPath(standing, accuracy));
    }
}
