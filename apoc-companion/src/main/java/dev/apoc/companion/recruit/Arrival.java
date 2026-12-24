package dev.apoc.companion.recruit;

import dev.apoc.companion.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Find dry, empty footing near the owner without loading a chunk for a summon. */
final class Arrival {
    private Arrival() {}

    static boolean place(ServerPlayer owner, CompanionEntity her) {
        if (!owner.isAlive() || owner.isSpectator() || owner.isRemoved()) return false;
        ServerLevel level = owner.serverLevel();
        BlockPos origin = owner.blockPosition();
        for (BlockPos p : BlockPos.withinManhattan(origin, 4, 2, 4)) {
            if (p.getX() == origin.getX() && p.getZ() == origin.getZ() || p.distSqr(origin) > 20) continue;
            if (!level.isLoaded(p) || !level.getWorldBorder().isWithinBounds(p) || level.isOutsideBuildHeight(p.above())) continue;
            BlockPos below = p.below();
            BlockState floor = level.getBlockState(below);
            if (!floor.isFaceSturdy(level, below, Direction.UP) || floor.is(Blocks.MAGMA_BLOCK)
                    || floor.is(Blocks.CAMPFIRE) || floor.is(Blocks.SOUL_CAMPFIRE) || floor.is(Blocks.CACTUS)) continue;
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            Vec3 feet = p.getBottomCenter();
            AABB box = her.getType().getDimensions().makeBoundingBox(feet);
            if (!level.noCollision(box) || !level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator()).isEmpty()) continue;
            her.moveTo(feet.x, feet.y, feet.z, owner.getYRot(), 0);
            her.setYHeadRot(owner.getYRot());
            her.setYBodyRot(owner.getYRot());
            her.setDeltaMovement(Vec3.ZERO);
            her.fallDistance = 0;
            return true;
        }
        return false;
    }
}
