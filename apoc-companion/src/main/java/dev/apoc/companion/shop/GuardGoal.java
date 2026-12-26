package dev.apoc.companion.shop;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.bandit.gun.Firearm;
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
 *
 * <p>As a companion she shoots the same way ({@code body.FireGoal}), at whom her player's rule of engagement lets her, but
 * her rounds are only what she carries ({@link #endless} false): out of them, she has nothing to shoot with and stops.
 */
public class GuardGoal extends Goal {
    /** Ticks with her gun up before her first round; rounds a burst (at least); ticks between bursts (at least). */
    static final int RAISE = 8, BURST = 3, PAUSE = 8;
    /** How far her rounds stray (degrees, as a bandit's spread): a good shot. */
    static final double SPREAD = 1.2;
    /** How fast she turns to what she shoots at (degrees a tick). */
    static final float TURN = 20;

    protected final CompanionEntity her;
    private @Nullable LivingEntity on;
    private int raised, burstLeft = BURST;
    private long pauseUntil, reloadUntil = -1;
    private boolean drawn;

    public GuardGoal(CompanionEntity her) {
        this(her, EnumSet.of(Flag.LOOK));
    }

    protected GuardGoal(CompanionEntity her, EnumSet<Flag> flags) {
        this.her = her;
        setFlags(flags);
    }

    /** Whether she guards in this way now: keeping shop. */
    protected boolean on() {
        return her.keepsShop();
    }

    /** Whether her rounds are without end (keeping shop, she restocks); else they are only what she carries. */
    protected boolean endless() {
        return true;
    }

    /** {@code plain}, how long she raises her gun or reloads it, or how far her rounds stray, by her skill with it: keeping shop, as it is. */
    protected double skilled(double plain, net.minecraft.resources.ResourceLocation what) {
        return plain;
    }

    /** Whether nothing she must not hit is in the way of a shot from {@code eye} at {@code point} on {@code target}. */
    protected boolean clearShot(LivingEntity target, Vec3 eye, Vec3 point) {
        return true;
    }

    @Override
    public boolean canUse() {
        return on() && dev.apoc.companion.hub.Duty.free(her) && her.threat() != null && (endless() || canFire());
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    /** Whether she is reloading, or there is a round in her gun or among what she carries for it. */
    private boolean canFire() {
        Firearm gun = her.firearm();
        return gun != null && (reloadUntil >= 0 || gun.loaded(her) || gun.hasRounds(her, Carried.of(her)));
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
        if (reloadUntil >= 0) {
            // Cut short, the reload is begun again next time: nothing was loaded yet.
            reloadUntil = -1;
            her.stopUsingItem();
        }
        Firearm gun = her.firearm();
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
        Firearm gun = her.firearm();
        if (gun == null) return;
        long now = her.level().getGameTime();
        if (!drawn) {
            gun.taken(her);
            gun.raise(her, true);
            drawn = true;
        }
        if (reloadUntil >= 0) {
            if (now < reloadUntil) return;
            reloadUntil = -1;
            if (endless()) {
                gun.load(her);
            } else {
                gun.load(her, Carried.of(her));
                Carried.flush(her);
                if (!gun.hasRounds(her, Carried.of(her))) her.say(dev.apoc.companion.Lines.LOW_AMMO); // her last magazine in
            }
        }
        if (!gun.loaded(her)) {
            if (!endless() && !gun.hasRounds(her, Carried.of(her))) return; // nothing to load: she stops (canUse)
            int ticks = Math.max(1, (int) Math.round(skilled(gun.reload(her), Skills.RELOAD_TIME)));
            her.reloading(ticks, true);
            reloadUntil = now + ticks;
            return;
        }
        if (++raised < Math.round(skilled(RAISE, Skills.RAISE_TIME)) || now < pauseUntil) return;
        Vec3 eye = her.getEyePosition(), point = Gunhand.point(target, Marksmanship.Part.CHEST);
        Vec3 aim = Gunhand.aim(eye, point, skilled(SPREAD, Skills.SPREAD), her.getRandom());
        // Only what she faces: her body turns to it first; and not through a friend.
        if (her.getViewVector(1).dot(point.subtract(eye).normalize()) < 0.9 || !clearShot(target, eye, point)) return;
        if (!dev.apoc.companion.brain.FireControl.silent(her) && gun.fire(her, aim, eye.distanceTo(point))) {
            her.fired();
            if (--burstLeft <= 0) {
                burstLeft = BURST + her.getRandom().nextInt(3);
                pauseUntil = now + PAUSE + her.getRandom().nextInt(10);
            }
        }
    }
}
