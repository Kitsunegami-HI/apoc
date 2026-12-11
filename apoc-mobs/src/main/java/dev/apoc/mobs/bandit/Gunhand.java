package dev.apoc.mobs.bandit;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What a bandit does with the gun in its hand. It sees to it alone, whatever its goals have its legs do meanwhile: with
 * its target in sight and in range it brings the gun up, and fires in bursts, stopping between them; and empty, it
 * reloads, for all to hear. How well, {@link BanditTier} says.
 */
public final class Gunhand {
    public enum Doing { NOTHING, RAISING, FIRING, WAITING, RELOADING }

    /** Out of sight for this long (ticks), what it was aiming at is let go of. */
    private static final int LOST = 20;
    /** It fires at what is no further than this to the side of where it looks: the cosine of 30 degrees. */
    private static final double FACING = Math.cos(Math.toRadians(30));

    private final Bandit bandit;
    private ItemStack stack = ItemStack.EMPTY;
    private @Nullable Firearm gun;
    private Doing doing = Doing.NOTHING;
    /** Ticks it goes on for; rounds, firing. */
    private int left;
    private int unseen;

    Gunhand(Bandit bandit) {
        this.bandit = bandit;
    }

    public Doing doing() {
        return doing;
    }

    public boolean reloading() {
        return doing == Doing.RELOADING;
    }

    /** Whether it holds a gun; else what it holds is for hitting with. */
    public boolean armed() {
        return gun != null;
    }

    /** Each tick, on the server. */
    void tick() {
        try {
            work();
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
        }
    }

    /** Has its gun full, there and then. */
    void load() {
        try {
            take();
            if (gun != null) gun.load(bandit);
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
        }
    }

    /** Looks what is in its hand. */
    private void take() {
        if (bandit.getMainHandItem() == stack) return;
        stack = bandit.getMainHandItem();
        gun = Firearms.of(stack);
        doing = Doing.NOTHING;
        bandit.setAiming(false);
        if (gun != null) gun.taken(bandit);
    }

    private void work() {
        take();
        if (gun == null) return;
        if (doing == Doing.RELOADING) {
            if (--left > 0) return;
            gun.load(bandit);
            turn(Doing.NOTHING, 0);
        }
        if (!gun.loaded(bandit)) {
            bandit.playSound(MobsSounds.BANDIT_RELOAD.get(), 2, 1);
            turn(Doing.RELOADING, gun.reload(bandit));
            return;
        }
        BanditTier tier = bandit.tier();
        LivingEntity foe = bandit.getTarget();
        if (foe == null || !foe.isAlive() || !bandit.closerThan(foe, tier.range()) || !bandit.getSensing().hasLineOfSight(foe)) {
            if (doing != Doing.NOTHING && ++unseen > LOST) turn(Doing.NOTHING, 0);
            return;
        }
        unseen = 0;
        Vec3 eye = bandit.getEyePosition(), body = foe.getBoundingBox().getCenter();
        bandit.getLookControl().setLookAt(body.x, body.y, body.z, 30, 30);
        RandomSource random = bandit.getRandom();
        switch (doing) {
            case NOTHING -> turn(Doing.RAISING, tier.raise());
            case RAISING, WAITING -> {
                if (--left <= 0) turn(Doing.FIRING, tier.burst().sample(random));
            }
            case FIRING -> {
                if (bandit.getViewVector(1).dot(body.subtract(eye).normalize()) < FACING) return;
                if (gun.fire(bandit, aim(eye, foe, tier.spread(), random), bandit.distanceTo(foe)) && --left <= 0) {
                    turn(Doing.WAITING, tier.pause().sample(random));
                }
            }
            default -> {}
        }
    }

    private void turn(Doing to, int left) {
        doing = to;
        this.left = left;
        boolean up = to == Doing.RAISING || to == Doing.FIRING || to == Doing.WAITING;
        if (up == bandit.isAiming()) return;
        bandit.setAiming(up);
        gun.raise(bandit, up);
    }

    /** Which way a shot from {@code from} at {@code at} goes: at the middle of its body, but for straying ({@link BanditTier#spread}). */
    public static Vec3 aim(Vec3 from, LivingEntity at, double spread, RandomSource random) {
        Vec3 ahead = at.getBoundingBox().getCenter().subtract(from).normalize();
        Vec3 right = Math.abs(ahead.y) > 0.99 ? new Vec3(1, 0, 0) : ahead.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(ahead);
        double far = Math.tan(spread * Mth.DEG_TO_RAD);
        return ahead.add(right.scale(random.nextGaussian() * far)).add(up.scale(random.nextGaussian() * far / 2)).normalize();
    }
}
