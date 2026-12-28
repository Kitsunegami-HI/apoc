package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.kind.Smash;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Raises its right arm over whoever is in reach and brings it down where they stood ({@link Smash}): it does not turn
 * meanwhile, so a step to the side is enough. Losing the arm stops it.
 */
public class SmashGoal extends Goal {
    /** How long the arm takes coming down and back, in ticks. */
    public static final int DOWN = 10;

    private final Infected mob;
    private @Nullable Smash smash;
    private int ticks;
    private float yaw;
    private long next;

    public SmashGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        smash = Smash.ALL.of(mob.getType());
        LivingEntity target = mob.getTarget();
        return smash != null && mob.hasSmashingArm() && target != null && target.isAlive() && mob.level().getGameTime() >= next
                && gap(target) <= smash.reach() * 0.8 && Math.abs(target.getY() - mob.getY()) < 2.5 && mob.getSensing().hasLineOfSight(target) && Decks.reaches(mob, target);
    }

    @Override
    public boolean canContinueToUse() {
        return smash != null && mob.hasSmashingArm() && ticks < smash.windUp() + DOWN;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        mob.getNavigation().stop();
        LivingEntity target = mob.getTarget();
        yaw = target == null ? mob.getYRot() : (float) (Mth.atan2(target.getZ() - mob.getZ(), target.getX() - mob.getX()) * Mth.RAD_TO_DEG) - 90;
        mob.setAct(smash.windUp());
        mob.playSound(MobsSounds.HEAVE.get(), 1.5F, 0.7F);
    }

    @Override
    public void tick() {
        if (smash == null || !(mob.level() instanceof ServerLevel level)) return;
        mob.setYRot(Mth.approachDegrees(mob.getYRot(), yaw, 30));
        mob.setYBodyRot(mob.getYRot());
        mob.setYHeadRot(mob.getYRot());
        if (++ticks == smash.windUp()) {
            mob.setAct(-DOWN);
            comeDown(level);
        }
    }

    @Override
    public void stop() {
        mob.setAct(0);
        next = mob.level().getGameTime() + (smash == null ? 0 : smash.cooldown());
    }

    private void comeDown(ServerLevel level) {
        Vec3 way = Vec3.directionFromRotation(0, yaw), at = mob.position().add(way.scale(smash.reach() * 0.6));
        // It is no weapon's blow nor a bite: with nobody's hand on it, it counts for what it is, blunt.
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Smash.DAMAGE), null, mob, mob.position());
        double cos = Math.cos(smash.angle() * Mth.DEG_TO_RAD);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(smash.reach(), 1, smash.reach()),
                e -> e != mob && e.isAlive() && !e.isSpectator() && !mob.isAlliedTo(e) && gap(e) <= smash.reach())) {
            Vec3 to = e.position().subtract(mob.position()).multiply(1, 0, 1);
            if (to.lengthSqr() > 1 && to.normalize().dot(way) < cos || !mob.getSensing().hasLineOfSight(e) || !Decks.reaches(mob, e) || !e.hurt(source, smash.damage())) continue;
            double push = 1.1 * (1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            e.push(way.x * push, 0.35 * push, way.z * push);
            e.hurtMarked = true;
        }
        level.playSound(null, at.x, at.y, at.z, MobsSounds.SMASH.get(), mob.getSoundSource(), 2, 0.8F);
        BlockState ground = level.getBlockState(BlockPos.containing(at).below());
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 40, 0.7, 0.1, 0.7, 0.2);
    }

    /** From its body to {@code e}'s over the ground. */
    private double gap(LivingEntity e) {
        return e.position().subtract(mob.position()).horizontalDistance() - (mob.getBbWidth() + e.getBbWidth()) / 2;
    }
}
