package dev.apoc.ark.mixin;

import dev.apoc.ark.ferry.FerryWays;
import java.util.List;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mobs find their way in and out of the ferries that stand, and round them ({@link FerryWays}). */
@Mixin(PathfindingContext.class)
abstract class PathfindingContextMixin implements FerryWays.Aware {
    @Unique
    private List<FerryWays> apoc_ark$ferries = List.of();

    /** Nobody finds a way for no mob, but Lithium asks what blocks are like with none. */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void apoc_ark$look(CollisionGetter level, Mob mob, CallbackInfo ci) {
        if (mob != null) apoc_ark$ferries = FerryWays.in(mob.level());
    }

    @Override
    public List<FerryWays> apoc_ark$ferries() {
        return apoc_ark$ferries;
    }

    /** Before vanilla's cache of what each block is like: a ferry comes and goes without a block changing. */
    @Inject(method = "getPathTypeFromState", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$ferry(int x, int y, int z, CallbackInfoReturnable<PathType> cir) {
        PathType type = apoc_ark$ferries.isEmpty() ? null : FerryWays.type(apoc_ark$ferries, x, y, z);
        if (type != null) cir.setReturnValue(type);
    }
}
