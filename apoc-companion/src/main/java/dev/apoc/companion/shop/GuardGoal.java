package dev.apoc.companion.shop;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * 千两 keeping shop shoots what comes at her ({@link CompanionEntity#threat}): the infected about her shop, and whoever has
 * hurt her, until they are down. She stands her ground (her shop is behind her), gun up a moment before she fires, in
 * short bursts; reloads when it is dry, with rounds without end (she restocks). Bandits and their bosses she leaves be,
 * as they leave her.
 */
public final class GuardGoal extends Goal {
    /** Ticks with her gun up before her first round; rounds a burst (at least); ticks between bursts (at least). */
    static final int RAISE = 8, BURST = 3, PAUSE = 8;
    /** How far her rounds stray (degrees, as a bandit's spread): a good shot. */
    static final double SPREAD = 1.2;
    /** How fast she turns to what she shoots at (degrees a tick). */
    static final float TURN = 20;

    private final CompanionEntity her;
    private @Nullable LivingEntity on;
    private int raised, burstLeft = BURST;
    private long pauseUntil, reloadUntil = -1;
    private boolean drawn;

    public GuardGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return her.keepsShop() && !her.downed() && her.threat() != null;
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
        raised = 0;
        drawn = false;
        her.getNavigation().stop();
    }

    @Override
    public void stop() {
        on = null;
        Firearm gun = gun();
        if (gun != null) gun.raise(her, false);
        her.setGun(Doing.Gun.HOLD);
    }

    @Override
    public void tick() {
        LivingEntity target = her.threat();
        if (target == null) return;
        if (target != on) {
            on = target;
            raised = 0;
        }
        her.getLookControl().setLookAt(target, 60, 60);
        // Standing, a mob's body does not turn after its head: she turns to it herself.
        float yaw = (float) (net.minecraft.util.Mth.atan2(target.getZ() - her.getZ(), target.getX() - her.getX()) * net.minecraft.util.Mth.RAD_TO_DEG) - 90;
        her.setYRot(net.minecraft.util.Mth.approachDegrees(her.getYRot(), yaw, TURN));
        her.yBodyRot = her.getYRot();
        her.setGun(Doing.Gun.AIM);
        Firearm gun = gun();
        if (gun == null) return;
        long now = her.level().getGameTime();
        if (!drawn) {
            gun.taken(her);
            gun.raise(her, true);
            drawn = true;
        }
        if (reloadUntil >= 0) {
            if (now < reloadUntil) return;
            gun.load(her);
            reloadUntil = -1;
        }
        if (!gun.loaded(her)) {
            int ticks = Math.max(1, gun.reload(her));
            her.reloading(ticks, true);
            reloadUntil = now + ticks;
            return;
        }
        if (++raised < RAISE || now < pauseUntil) return;
        Vec3 eye = her.getEyePosition(), point = Gunhand.point(target, Marksmanship.Part.CHEST);
        Vec3 aim = Gunhand.aim(eye, point, SPREAD, her.getRandom());
        // Only what she faces: her body turns to it first.
        if (her.getViewVector(1).dot(point.subtract(eye).normalize()) < 0.9) return;
        if (gun.fire(her, aim, eye.distanceTo(point))) {
            her.fired();
            if (--burstLeft <= 0) {
                burstLeft = BURST + her.getRandom().nextInt(3);
                pauseUntil = now + PAUSE + her.getRandom().nextInt(10);
            }
        }
    }

    private @Nullable Firearm gun() {
        try {
            return Firearms.of(her.getMainHandItem());
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            return null;
        }
    }
}
