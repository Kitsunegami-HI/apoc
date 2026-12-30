package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Bulwark;
import dev.apoc.mobs.kind.Smash;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

/** One sweep across the space ahead. Hard blocks can take several blows. */
public final class BulwarkBlow {
    public static final int WIND_UP = 24, RECOVER = 20, INTERVAL = 60;
    public static final double REACH = 4.5;
    /** Half the breadth it strikes free, a little more than its own. */
    private static final double HALF = 0.99;
    private record Dent(BlockState state, int ticks) {}
    private Map<BlockPos, Dent> dents = Map.of();

    /** The same sixty degrees either side of the centre for a blow and for the wall. */
    public static boolean inFront(float yaw, double x, double z) {
        double angle = Math.toRadians(yaw);
        return z * Math.cos(angle) - x * Math.sin(angle) >= 0.5 * Math.hypot(x, z) - 1.0e-8;
    }

    public boolean blocked(Bulwark mob) {
        return wall(mob, false);
    }

    public void sweep(Bulwark mob, ServerLevel level) {
        mob.playSound(MobsSounds.BULWARK_BLOW.get(), 2, 1);
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(Smash.DAMAGE), null, mob, mob.position());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(REACH),
                e -> Targets.fair(mob, e) && mob.canAttack(e))) {
            Vec3 to = e.position().subtract(mob.position());
            if (to.lengthSqr() > REACH * REACH || !inFront(mob.getYRot(), to.x, to.z) || !mob.hasLineOfSight(e)) continue;
            if (e.hurt(source, (float) mob.getAttributeValue(Attributes.ATTACK_DAMAGE))) {
                e.knockback(1.5, -to.x, -to.z);
                e.hurtMarked = true;
            }
        }
        wall(mob, true);
    }

    /** Take what its body meets first on its way, in a corner both sides of it. Once the lower three rows are gone, clear headroom too. */
    private boolean wall(Bulwark mob, boolean hit) {
        Vec3 way = Vec3.directionFromRotation(0, mob.getYRot());
        Map<BlockPos, Dent> next = hit ? new HashMap<>() : Map.of();
        for (double ahead = 0.25; ahead < REACH - 1; ahead += 0.5) {
            Vec3 on = mob.position().add(way.scale(ahead));
            AABB body = new AABB(on.x - HALF, on.y, on.z - HALF, on.x + HALF, mob.getBoundingBox().maxY, on.z + HALF);
            int bottom = -1;
            for (int y = 0; y < Math.max(3, Math.ceil(mob.getBbHeight())) && (bottom < 0 || y < bottom + 3); y++) {
                for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(on.x - HALF, on.y + y, on.z - HALF), BlockPos.containing(on.x + HALF, on.y + y, on.z + HALF))) {
                    double dx = at.getX() + 0.5 - mob.getX(), dz = at.getZ() + 0.5 - mob.getZ();
                    if (dx * dx + dz * dz > REACH * REACH || !inFront(mob.getYRot(), dx, dz)) continue;
                    BlockState state = mob.level().getBlockState(at);
                    var shape = state.getCollisionShape(mob.level(), at);
                    if (shape.isEmpty() || !Shapes.joinIsNotEmpty(shape.move(at.getX(), at.getY(), at.getZ()), Shapes.create(body), BooleanOp.AND)
                            || !Breaking.allowed(mob, at, state)) continue;
                    // What it can step over does not stop it; a blow takes that along with the rest.
                    double up = at.getY() + shape.max(Direction.Axis.Y) - mob.getY();
                    if (!hit && up <= mob.maxUpStep() && !mob.level().getBlockCollisions(mob, mob.getBoundingBox().move(way.scale(ahead)).move(0, up, 0)).iterator().hasNext()) continue;
                    if (!hit) return true;
                    if (bottom < 0) bottom = y;
                    Dent old = dents.get(at);
                    int ticks = old != null && old.state == state ? old.ticks + INTERVAL : WIND_UP;
                    if (ticks * 2 < BreachGoal.ticks(mob, at, state, true) || !Breaking.tryBreak(mob, at)) next.put(at.immutable(), new Dent(state, ticks));
                }
            }
            if (bottom >= 0) break;
        }
        if (hit) dents = next;
        return false;
    }
}
