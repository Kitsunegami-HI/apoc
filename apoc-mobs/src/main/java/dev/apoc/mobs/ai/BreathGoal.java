package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.kind.Breath;
import dev.apoc.mobs.kind.Puddle;
import dev.apoc.mobs.npc.Smoke;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Breathes fire over whoever is before it ({@link Breath}): stops, brightens in the chest, then breathes for a while,
 * turning too slowly to keep up with someone who runs round it. What it breathed on burns on for a little.
 */
public class BreathGoal extends Goal {
    /** How often the fire bites, in ticks. */
    private static final int EVERY = 10;

    private final Infected mob;
    private @Nullable Breath breath;
    private int ticks;
    private long next;

    public BreathGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        breath = Breath.ALL.of(mob.getType());
        LivingEntity target = mob.getTarget();
        return breath != null && target != null && target.isAlive() && mob.level().getGameTime() >= next
                && mob.distanceTo(target) <= breath.range() && Smoke.sees(mob, target);
    }

    /** Once it breathes it breathes to the end, target or none. */
    @Override
    public boolean canContinueToUse() {
        return breath != null && ticks < breath.windUp() + breath.ticks() && (ticks >= breath.windUp() || mob.getTarget() != null);
    }

    @Override
    public boolean isInterruptable() {
        return false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        mob.getNavigation().stop();
        mob.setAct(breath.windUp());
        mob.playSound(MobsSounds.INHALE.get(), 1.4F, 1);
    }

    @Override
    public void tick() {
        if (breath == null || !(mob.level() instanceof ServerLevel level)) return;
        boolean breathing = ticks >= breath.windUp();
        LivingEntity target = mob.getTarget();
        if (target != null) face(target, breathing ? breath.turn() : 30);
        if (ticks == breath.windUp()) {
            mob.setAct(-breath.ticks());
            mob.playSound(MobsSounds.BREATH.get(), 2, 1);
        }
        if (breathing && (ticks - breath.windUp()) % EVERY == 0) burn(level);
        ticks++;
        if (ticks == breath.windUp() + breath.ticks()) {
            for (float reach : new float[] {0.5F, 1}) {
                Vec3 at = mouth().add(forward().scale(breath.range() * reach * 0.9));
                if (clear(level, mouth(), at)) Puddle.spill(level, breath.puddle(), at, mob);
            }
        }
    }

    @Override
    public void stop() {
        mob.setAct(0);
        next = mob.level().getGameTime() + (breath == null ? 0 : breath.cooldown());
    }

    /** Turns body and head towards {@code target}, by {@code most} degrees. */
    private void face(LivingEntity target, float most) {
        double dx = target.getX() - mob.getX(), dz = target.getZ() - mob.getZ();
        float yaw = Mth.approachDegrees(mob.yBodyRot, (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, most);
        mob.setYRot(yaw);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        double dy = target.getY(0.5) - mob.getEyeY();
        mob.setXRot(Mth.clamp((float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG), -40, 40));
    }

    private Vec3 mouth() {
        return mob.getEyePosition().add(0, -0.2, 0);
    }

    private Vec3 forward() {
        return Vec3.directionFromRotation(mob.getXRot(), mob.yBodyRot);
    }

    private void burn(ServerLevel level) {
        Vec3 mouth = mouth(), forward = forward();
        double cos = Math.cos(breath.angle() * Mth.DEG_TO_RAD), range = breath.range();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Puddle.FIRE_DAMAGE), null, mob, mouth);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(range), e -> e != mob && e.isAlive() && !e.isSpectator() && !e.fireImmune())) {
            Vec3 way = e.getBoundingBox().getCenter().subtract(mouth);
            // Someone right before it fills its sight, wherever their middle is.
            if (way.length() > range + e.getBbWidth() / 2 || way.length() > 1 && way.normalize().dot(forward) < cos || !clear(level, mouth, e.getBoundingBox().getCenter())) continue;
            e.igniteForSeconds(3);
            e.hurt(source, breath.perSecond() * EVERY / 20);
        }
    }

    private boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
    }
}
