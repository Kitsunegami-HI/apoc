package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.Terrain;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.entity.Boats;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Non-combat formation recovery only. Never load a chunk or override a posted guard, care or combat assignment. */
final class CatchUp {
    static final int REJOIN_SQR = 48 * 48;
    private static final int[] FLOORS = {0, 1, -1};

    private CatchUp() {}

    static double pace(double leaderSpeed, double lag) {
        double extra = Math.clamp((lag - 4) / 4, 0, 1) * .10 + Math.clamp((lag - 8) / 8, 0, 1) * .15;
        return Math.clamp(leaderSpeed, Body.SPRINTING, Body.SPRINT_JUMPING) * (1.05 + extra);
    }

    static boolean returnToOwner(CompanionEntity her, SquadBrain brain, Job job) {
        if (job.kind() != Job.Kind.FORMATION || brain.fighting() || her.isPassenger() || her.isVehicle()
                || her.isLeashed() || her.getTarget() != null && her.getTarget().isAlive()) return false;
        var owner = SquadBrains.withOwner(her);
        if (owner == null || !owner.getUUID().equals(job.leader()) || her.distanceToSqr(owner) < REJOIN_SQR
                || SquadBrain.down(owner) || !Duty.free(her) || CraftCabin.get().aboard(owner)
                || CraftCabin.get().placed(her)) return false;
        var orders = Squads.orders(owner);
        var order = orders.standing(her.getUUID()).kind();
        if (order != OrderKind.FOLLOW && order != OrderKind.REGROUP
                || orders.help(her.getUUID()) != null || orders.focus(her.getUUID()) != null
                || orders.bed(her.getUUID()) != null) return false;

        Entity boat = Decks.under(owner);
        if (boat != null) {
            Vec3 deck = Boats.walkable().deck(boat, owner).orElse(null);
            return deck != null && owner.level().noBlockCollision(her, her.getDimensions(Pose.STANDING).makeBoundingBox(deck))
                    && rejoin(her, brain, deck);
        }
        // Search near the player's floor, not a heightmap (which could place her on the roof).
        var level = owner.serverLevel();
        Vec3 best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int ring = 2; ring <= 5; ring++) {
            for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                for (int dy : FLOORS) {
                    BlockPos pos = owner.blockPosition().offset(dx, dy, dz);
                    Vec3 at = Vec3.atBottomCenterOf(pos);
                    double distance = at.distanceToSqr(job.anchor());
                    if (distance >= nearest || !level.hasChunksAt(pos.offset(-2, -1, -2), pos.offset(2, 2, 2))
                            || !level.getWorldBorder().isWithinBounds(pos) || !Spots.ok(her, brain, pos)) continue;
                    var box = her.getDimensions(Pose.STANDING).makeBoundingBox(at);
                    if (!level.noCollision(her, box) || level.containsAnyLiquid(box)
                            || !level.getBlockCollisions(her, box.move(0, -.08, 0)).iterator().hasNext()
                            || !level.getEntities(her, box.inflate(.6, 0, .6), e -> e.isAlive() && !e.isSpectator()).isEmpty()) continue;
                    if (level.clip(new ClipContext(owner.getEyePosition(), at.add(0, 1, 0),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS) continue;
                    if (!Terrain.safe(her, pos)) continue;
                    nearest = distance;
                    best = at;
                }
            }
        }
        return best != null && rejoin(her, brain, best);
    }

    private static boolean rejoin(CompanionEntity her, SquadBrain brain, Vec3 best) {
        her.getNavigation().stop();
        her.teleportTo(best.x, best.y, best.z);
        her.setDeltaMovement(Vec3.ZERO);
        her.resetFallDistance();
        brain.board().claim(her.getUUID(), best);
        return true;
    }
}
