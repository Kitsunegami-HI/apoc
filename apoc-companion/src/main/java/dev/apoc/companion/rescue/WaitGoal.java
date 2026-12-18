package dev.apoc.companion.rescue;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Spots;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import java.util.EnumSet;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Her owner dead while she lives (design doc: companions, 倒下、待救和复活: 守在主人的尸体附近、躲着，不主动去打): she keeps watch by
 * his corpse ({@link Rescues#watch}), crouched beside it; with an enemy about she knows of, in a spot near it out of that
 * one's sight. She starts no fight: she is out of her squad's brain meanwhile, so she fires only at what closes on her,
 * and her reflexes are her own. Ends when he comes back for her, or she goes home at the map's refresh ({@link Rescues}).
 */
public final class WaitGoal extends Goal {
    /** How near his corpse she keeps (blocks), and how far from it she looks for a hidden spot. */
    static final double BESIDE = 2.5, HIDE_WITHIN = 6;
    /** Ticks between two looks for her spot. */
    static final int AGAIN = 40;

    private final CompanionEntity her;
    private @Nullable BlockPos spot;
    private long next;

    public WaitGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (her.level().isClientSide() || her.getOwnerUUID() == null || !Duty.canAct(her) || SquadBrains.of(her) != null) return false;
        Hires.Watch watch = Rescues.watch(her);
        return watch != null && watch.by().dimension().equals(her.level().dimension());
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        spot = null;
        next = 0;
    }

    @Override
    public void stop() {
        spot = null;
        her.getNavigation().stop();
        if (her.stance() == Doing.Stance.CROUCH) her.setStance(Doing.Stance.STAND);
    }

    @Override
    public void tick() {
        Hires.Watch watch = Rescues.watch(her);
        if (watch == null) return;
        Vec3 corpse = Vec3.atBottomCenterOf(watch.by().pos());
        long now = her.level().getGameTime();
        LivingEntity enemy = nearestKnown();
        if (now >= next || spot == null) {
            next = now + AGAIN;
            spot = enemy != null ? hidden(corpse, enemy) : null;
            if (spot == null && her.position().distanceTo(corpse) > BESIDE) spot = Spots.pick(her, null, corpse, BESIDE, false, her.getYRot(), false);
        }
        if (spot != null && her.position().distanceTo(Vec3.atBottomCenterOf(spot)) > 0.8) {
            if (her.stance() != Doing.Stance.STAND) her.setStance(Doing.Stance.STAND);
            if (her.getNavigation().isDone()) her.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, enemy != null ? 1.2 : 0.8);
            return;
        }
        her.getNavigation().stop();
        if (her.stance() != Doing.Stance.CROUCH) her.setStance(Doing.Stance.CROUCH);
        if (enemy != null) her.getLookControl().setLookAt(enemy, 30, 30);
        else her.getLookControl().setLookAt(corpse.x, corpse.y + 0.3, corpse.z);
    }

    /** The nearest of the enemies she knows of, by her own senses; null for none. */
    private @Nullable LivingEntity nearestKnown() {
        LivingEntity best = null;
        double nearest = Double.MAX_VALUE;
        for (Map.Entry<LivingEntity, ?> e : her.awareness().known().entrySet()) {
            LivingEntity foe = e.getKey();
            if (!foe.isAlive()) continue;
            double d = foe.distanceToSqr(her);
            if (d < nearest) {
                nearest = d;
                best = foe;
            }
        }
        return best;
    }

    /** A spot within {@link #HIDE_WITHIN} of his corpse where {@code from} cannot see her chest, the nearest to her; null for none. */
    private @Nullable BlockPos hidden(Vec3 corpse, LivingEntity from) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        BlockPos centre = BlockPos.containing(corpse);
        int r = (int) HIDE_WITHIN;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > HIDE_WITHIN * HIDE_WITHIN) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos pos = centre.offset(dx, dy, dz);
                    if (!Spots.ok(her, null, pos) || !hiddenFrom(Vec3.atBottomCenterOf(pos), from)) continue;
                    double d = her.distanceToSqr(Vec3.atBottomCenterOf(pos));
                    if (d < nearest) {
                        nearest = d;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    /** Whether one crouched at {@code feet} is out of {@code from}'s sight. */
    private static boolean hiddenFrom(Vec3 feet, LivingEntity from) {
        return from.level().clip(new ClipContext(from.getEyePosition(), feet.add(0, 0.8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from))
                .getType() != HitResult.Type.MISS;
    }
}
