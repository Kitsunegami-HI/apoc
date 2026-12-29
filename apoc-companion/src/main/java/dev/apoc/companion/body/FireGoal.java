package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.shop.GuardGoal;
import java.util.EnumSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A companion fires as she did keeping shop ({@link GuardGoal}: standing, a moment to raise her gun, short bursts,
 * reloading from what she carries), at whom the rule of engagement lets her ({@link CompanionEntity#threat}, by
 * {@link dev.apoc.companion.brain.FireControl}). Never with one of her squad in the way: she holds the shot, and steps
 * aside for a clear one. Combat proper (cover, peeking, staggered reloads) comes with the next part of the squad AI.
 */
public final class FireGoal extends GuardGoal {
    /** How close to her line of fire one of her squad must be to hold her shot (blocks); how long held before she steps aside (ticks). */
    static final double IN_THE_WAY = 0.5;
    static final int STEP_AFTER = 10;

    private int blocked;

    public FireGoal(CompanionEntity her) {
        super(her, EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /**
     * Not at a fighting job: that her fighting body fires for ({@link Fight}). Nor with her gun jammed (lib 1.35.0): it does
     * not fire till she has cleared it, at her job ({@link Unjamming}); nor worn out, nor while she draws a gun or puts one
     * away ({@link Holster}).
     */
    @Override
    protected boolean on() {
        return her.getOwnerUUID() != null && !dev.apoc.companion.brain.FireControl.silent(her)
                && !dev.apoc.companion.brain.WorkCover.protectedWork(her)
                && her.body().job().kind() != dev.apoc.companion.brain.Job.Kind.SEARCH
                && !her.keepsShop() && !her.body().job().kind().fighting() && !dev.apoc.companion.brain.Jams.jammed(her)
                && !her.body().holster().switching() && !dev.apoc.companion.brain.Guns.wornOut(her.getMainHandItem());
    }

    @Override
    protected boolean endless() {
        return false;
    }

    @Override
    protected double skilled(double plain, net.minecraft.resources.ResourceLocation what) {
        return plain * dev.apoc.companion.GunSkill.times(her, what);
    }

    /**
     * Clear of her squad: no squad player or companion within {@link #IN_THE_WAY} of the line to it. Kept from her shot a
     * while, she steps aside, across the line, for a clear one.
     */
    @Override
    protected boolean clearShot(LivingEntity target, Vec3 eye, Vec3 point) {
        SquadBrain brain = SquadBrains.of(her);
        if (brain == null) return true;
        AABB along = new AABB(eye, point).inflate(IN_THE_WAY);
        for (Entity e : her.level().getEntities(her, along, e -> e != target && brain.ours(e))) {
            if (e.getBoundingBox().inflate(IN_THE_WAY).clip(eye, point).isPresent()) {
                if (++blocked >= STEP_AFTER && her.getNavigation().isDone()) stepAside(brain, e, point);
                return false;
            }
        }
        blocked = 0;
        return true;
    }

    /** A step across her line to {@code point}, away from {@code friend}, to a spot of her own. */
    private void stepAside(SquadBrain brain, Entity friend, Vec3 point) {
        blocked = 0;
        if (her.aboard() != null) return;
        Vec3 line = point.subtract(her.position()), across = new Vec3(-line.z, 0, line.x).normalize();
        if (across.dot(friend.position().subtract(her.position())) > 0) across = across.scale(-1);
        net.minecraft.core.BlockPos spot = Spots.pick(her, brain, her.position().add(across.scale(2)), 1.5, false, her.getYRot(), false);
        if (spot != null) her.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.2);
    }

    @Override
    public void stop() {
        super.stop();
        blocked = 0;
    }
}
