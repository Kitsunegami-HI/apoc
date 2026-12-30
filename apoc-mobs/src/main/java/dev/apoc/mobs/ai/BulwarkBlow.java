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
import net.minecraft.world.phys.Vec3;

/** One sweep across the space ahead. Hard blocks can take several blows. */
public final class BulwarkBlow {
    public static final int WIND_UP = 24, RECOVER = 20, INTERVAL = 60;
    public static final double REACH = 4.5;
    private static final int[] ACROSS = {0, -1, 1};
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

    /** Take the nearest face first. Once the lower three rows are gone, clear headroom too. */
    private boolean wall(Bulwark mob, boolean hit) {
        Direction forward = mob.getDirection();
        Direction side = forward.getClockWise();
        Vec3 way = Vec3.directionFromRotation(0, mob.getYRot());
        double stride = 1 / Math.max(Math.abs(way.x), Math.abs(way.z));
        Map<BlockPos, Dent> next = hit ? new HashMap<>() : Map.of();
        for (int depth = 1; depth <= 4; depth++) {
            BlockPos middle = BlockPos.containing(mob.position().add(way.scale(depth * stride)));
            int bottom = -1;
            for (int y = 0; y < Math.max(3, Math.ceil(mob.getBbHeight())) && (bottom < 0 || y < bottom + 3); y++) {
                for (int x : ACROSS) {
                    BlockPos at = middle.above(y).relative(side, x);
                    double dx = at.getX() + 0.5 - mob.getX(), dz = at.getZ() + 0.5 - mob.getZ();
                    if (dx * dx + dz * dz > REACH * REACH || !inFront(mob.getYRot(), dx, dz)) continue;
                    BlockState state = mob.level().getBlockState(at);
                    var shape = state.getCollisionShape(mob.level(), at);
                    if (shape.isEmpty() || at.getY() + shape.max(Direction.Axis.Y) <= mob.getY()
                            || at.getY() + shape.min(Direction.Axis.Y) >= mob.getBoundingBox().maxY || !Breaking.allowed(mob, at, state)) continue;
                    // What it can step over does not stop it; a blow takes that along with the rest.
                    if (!hit && at.getY() + shape.max(Direction.Axis.Y) <= mob.getY() + mob.maxUpStep()) continue;
                    if (!hit) return true;
                    if (bottom < 0) bottom = y;
                    Dent old = dents.get(at);
                    int ticks = old != null && old.state == state ? old.ticks + INTERVAL : WIND_UP;
                    if (ticks * 2 < BreachGoal.ticks(mob, at, state, true) || !Breaking.tryBreak(mob, at)) next.put(at, new Dent(state, ticks));
                }
            }
            if (bottom >= 0) break;
        }
        if (hit) dents = next;
        return false;
    }
}
