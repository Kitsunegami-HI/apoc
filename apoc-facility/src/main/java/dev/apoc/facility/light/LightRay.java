package dev.apoc.facility.light;

import dev.apoc.facility.military.MilitaryBlocks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Where a ray of a lamp's light ends: at a block or water ({@code hit}), at nothing (null), or, so far as anyone can
 * tell, at a chunk that is not loaded ({@code known} false). It loads none.
 */
record LightRay(@Nullable BlockHitResult hit, boolean known) {
    private static final LightRay NOTHING = new LightRay(null, true), UNLOADED = new LightRay(null, false);
    /** This near the lamp, only a block that shuts out light stops it: not the sandbags and railings it stands behind. */
    private static final double NEAR = 3;

    static LightRay cast(Level level, BlockPos lamp, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (in, at) -> {
            if (at.equals(lamp) || in.isOutsideBuildHeight(at)) return null;
            LevelChunk chunk = in.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (chunk == null) return UNLOADED;
            BlockState state = chunk.getBlockState(at);
            if (state.isAir() || state.is(MilitaryBlocks.MAST_POLE.get()) || !state.canOcclude() && at.closerToCenterThan(from, NEAR)) return null;
            BlockPos pos = at.immutable();
            BlockHitResult hit = state.getVisualShape(chunk, pos, CollisionContext.empty()).clip(from, to, pos);
            FluidState fluid = state.getFluidState();
            BlockHitResult wet = fluid.isEmpty() ? null : fluid.getShape(chunk, pos).clip(from, to, pos);
            if (hit == null || wet != null && wet.getLocation().distanceToSqr(from) < hit.getLocation().distanceToSqr(from)) hit = wet;
            return hit == null ? null : new LightRay(hit, true);
        }, in -> NOTHING);
    }
}
