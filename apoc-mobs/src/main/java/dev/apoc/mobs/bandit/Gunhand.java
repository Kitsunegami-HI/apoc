package dev.apoc.mobs.bandit;

import dev.apoc.lib.service.GunRounds;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.EnumSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a bandit does with the gun in its hand. It sees to it alone, whatever its goals have its legs do meanwhile: with
 * its target in sight and in range it brings the gun up, and fires in bursts, stopping between them; and empty, it
 * reloads, for all to hear. How well, its tier's {@link Marksmanship} says: where on the body it aims, among what of it is
 * in sight, and how far each round strays from there. Suppressed (its tactics' {@code pinned_at}), it holds its fire. A
 * tier that loads special rounds ({@link BanditTier#rounds}) has its gun loaded with them each time.
 */
public final class Gunhand {
    public enum Doing { NOTHING, RAISING, FIRING, WAITING, RELOADING }

    /** Out of sight for this long (ticks), what it was aiming at is let go of. */
    private static final int LOST = 20;
    /** It fires at what is no further than this to the side of where it looks: the cosine of 30 degrees. */
    private static final double FACING = Math.cos(Math.toRadians(30));
    /** How much less suppressed than it was to hold its fire it has to be to fire again. */
    private static final float UNPIN = 0.3F;
    /** How much more its rounds stray, blinded (a flashbang), firing where it last saw someone. */
    private static final double BLINDED = 4;

    private final Bandit bandit;
    private ItemStack stack = ItemStack.EMPTY;
    private @Nullable Firearm gun;
    private Doing doing = Doing.NOTHING;
    /** Ticks it goes on for; rounds, firing. */
    private int left;
    private int unseen;
    /** Whom its gun is on, and for how many ticks; rounds of this burst fired; the part it aims at this burst. */
    private @Nullable LivingEntity on;
    private int onTicks, inBurst;
    private @Nullable Marksmanship.Part part;
    private @Nullable Vec3 lastSniperAim;
    private @Nullable Boolean nextSniperHit;
    private boolean pinned;
    /** Out of rounds: nothing in the gun, no magazine left. */
    private boolean out;
    /** Ticks it has waited to reload, while half its squad reloads; whether it waits now. */
    private int waited;
    private boolean waiting;
    /** How long (ticks) it waits for its squad to reload before it does all the same. */
    private static final int WAIT_FOR = 40;

    Gunhand(Bandit bandit) {
        this.bandit = bandit;
    }

    public Doing doing() {
        return doing;
    }

    public boolean reloading() {
        return doing == Doing.RELOADING;
    }

    /** Whether it has nothing left to fire: its gun empty, and no magazine to load. */
    public boolean outOfAmmo() {
        return out;
    }

    /** Whether it waits to reload, empty, while half its squad reloads. */
    public boolean waiting() {
        return waiting;
    }

    /** Whether it holds its fire, suppressed. */
    public boolean pinned() {
        return pinned;
    }

    /** Whether it holds a gun; else what it holds is for hitting with. */
    public boolean armed() {
        return gun != null;
    }

    /** The part it aims at this burst; null between. */
    public @Nullable Marksmanship.Part aimingAt() {
        return part;
    }

    /** What it shoots with, if a gun. */
    public @Nullable Firearm gun() {
        return gun;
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
            if (gun != null) fill();
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
        }
    }

    /** Loads its gun full, with the special rounds of the weapon in hand if it has any. */
    private void fill() {
        gun.load(bandit);
        bandit.roundsInHand().ifPresent(round -> GunRounds.get().fill(bandit.getMainHandItem(), round));
    }

    /** Whether, {@code suppression} suppressed, it holds its fire. */
    private void pin(float suppression) {
        float at = bandit.tier().fighting().pinnedAt();
        if (!pinned && suppression >= at) pinned = true;
        else if (pinned && suppression < at - UNPIN) pinned = false;
    }

    /** Looks what is in its hand. */
    private void take() {
        if (bandit.getMainHandItem() == stack) return;
        if (gun != null && bandit.isAiming()) gun.raise(bandit, false); // the one put away let down
        stack = bandit.getMainHandItem();
        gun = Firearms.of(stack);
        doing = Doing.NOTHING;
        part = null;
        inBurst = 0;
        out = waiting = false; // another weapon: whether that one has rounds is still to see
        waited = 0;
        lastSniperAim = null;
        nextSniperHit = null;
        if (gun == null) pinned = false;
        bandit.setAiming(false);
        bandit.setLaser(null);
        if (gun != null) gun.taken(bandit);
    }

    private void work() {
        take();
        if (gun == null) return;
        if (bandit.gunnery().manned() != null) {
            // On a fixed weapon its own gun is down; a reload under way is put off till it is back on its feet. Pinned
            // down or not, as on its feet: the weapon is held as its gun would be.
            pin(bandit.awareness().suppression());
            if (doing != Doing.NOTHING && doing != Doing.RELOADING) turn(Doing.NOTHING, 0);
            return;
        }
        if (doing == Doing.RELOADING) {
            if (--left > 0) return;
            if (bandit.takeLoad(gun)) fill(); // what it carries goes into the gun only now: saved mid-reload, none is lost
            turn(Doing.NOTHING, 0);
        }
        if (!gun.loaded(bandit)) {
            // Not all at once: with half its squad reloading, it waits its turn (in cover), a while.
            java.util.List<Bandit> squad = bandit.brain().squad();
            waiting = waited < WAIT_FOR && Squad.reloading(squad, bandit) * 2 >= squad.size();
            if (waiting) {
                waited++;
                return;
            }
            waited = 0;
            if (!bandit.hasLoad(gun)) {
                if (!out) turn(Doing.NOTHING, 0);
                out = true;
                return;
            }
            bandit.playSound(MobsSounds.BANDIT_RELOAD.get(), 2, 1);
            turn(Doing.RELOADING, gun.reload(bandit));
            return;
        }
        out = false;
        Awareness awareness = bandit.awareness();
        float suppression = awareness.suppression();
        pin(suppression);
        Marksmanship m = bandit.shooting();
        java.util.Optional<BanditTier.Sniper> sniper = !bandit.sidearmOut() && !bandit.meleeOut()
                ? bandit.tier().sniper().filter(s -> !s.chances().isEmpty()) : java.util.Optional.empty();
        LivingEntity foe = bandit.getTarget();
        Awareness.Sighting seen = foe == null ? null : awareness.of(foe);
        // Told to keep them down, it fires where it last saw them, though it cannot see them now.
        boolean blind = seen != null && !seen.inSight() && bandit.brain().intent() == Brain.Intent.SUPPRESS;
        // Firing blind, where it reckons they are: where it last saw or heard them, or on from there in smoke.
        Vec3 reckoned = blind ? bandit.brain().guess(foe, seen) : null;
        boolean sniperHold = sniper.isPresent() && doing != Doing.NOTHING && unseen < LOST && lastSniperAim != null
                && foe != null && foe.isAlive() && !pinned && bandit.position().distanceTo(foe.position()) <= m.range();
        if (pinned || foe == null || !foe.isAlive() || seen == null
                || (!(seen.inSight() || blind) && !sniperHold)
                || bandit.position().distanceTo(blind ? reckoned : foe.position()) > m.range()) {
            bandit.setLaser(null);
            if (doing != Doing.NOTHING && ++unseen > LOST) {
                turn(Doing.NOTHING, 0);
                on = null;
            }
            return;
        }
        unseen = seen.inSight() || blind ? 0 : unseen + 1;
        if (foe != on) {
            on = foe;
            onTicks = 0;
            part = null;
            lastSniperAim = null;
            nextSniperHit = null;
        } else {
            onTicks++;
        }
        RandomSource random = bandit.getRandom();
        Vec3 eye = bandit.getEyePosition();
        Vec3 point = blind ? reckoned.add(0, foe.getBbHeight() * Marksmanship.Part.CHEST.height, 0) : aimPoint(foe, m, eye, random);
        if (sniper.isPresent()) {
            if (point != null) lastSniperAim = point;
            boolean telegraph = doing == Doing.RAISING || doing == Doing.FIRING || (doing == Doing.WAITING && left <= m.raise());
            Vec3 aimTarget = point != null ? point : lastSniperAim;
            if (sniper.get().laser() && telegraph && aimTarget != null) {
                HitResult hit = bandit.level().clip(new ClipContext(eye, aimTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit));
                bandit.setLaser(hit.getType() == HitResult.Type.MISS ? aimTarget : hit.getLocation());
            } else {
                bandit.setLaser(null);
            }
        } else {
            bandit.setLaser(null);
        }
        Vec3 look = point != null ? point : (sniperHold ? lastSniperAim : foe.getBoundingBox().getCenter());
        bandit.getLookControl().setLookAt(look.x, look.y, look.z, bandit.maxTurnSpeed(), 30);
        switch (doing) {
            case NOTHING -> turn(Doing.RAISING, m.raise());
            case RAISING, WAITING -> {
                if (--left <= 0) {
                    turn(Doing.FIRING, m.burst().sample(random));
                    inBurst = 0;
                    part = null;
                }
            }
            case FIRING -> {
                if (sniper.isPresent()) {
                    Vec3 fireAt = point != null ? point : lastSniperAim;
                    if (fireAt == null || bandit.getViewVector(1).dot(fireAt.subtract(eye).normalize()) < FACING) return;
                    if (nextSniperHit == null) nextSniperHit = random.nextFloat() < sniper.get().chance(bandit.sniperShotsOn(foe));
                    if (gun.fireInstant(bandit, eye, fireAt, foe, sniper.get().damage(), !nextSniperHit)) {
                        bandit.noteSniperShot(foe);
                        nextSniperHit = null;
                        lastSniperAim = null;
                        bandit.setLaser(null);
                        inBurst++;
                        if (--left <= 0) turn(Doing.WAITING, m.pause().sample(random));
                    }
                    return;
                }
                if (point == null || bandit.getViewVector(1).dot(look.subtract(eye).normalize()) < FACING) return;
                double spread = m.spread() * m.straying(onTicks / 20.0, inBurst, awareness.gait(foe), moving(),
                        suppression, bandit.getHealth() < bandit.getMaxHealth() / 2, blind || seen.hard())
                        * (bandit.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) ? BLINDED : 1);
                if (gun.fire(bandit, aim(eye, point, spread, random), blind ? eye.distanceTo(point) : bandit.distanceTo(foe))) {
                    if (bandit.sidearmOut()) bandit.noteSidearmShot();
                    inBurst++;
                    if (--left <= 0) turn(Doing.WAITING, m.pause().sample(random));
                }
            }
            default -> {}
        }
    }

    /** Where on {@code foe} to aim this round: the part of this burst, while in sight; else another, by the data. Null for none. */
    private @Nullable Vec3 aimPoint(LivingEntity foe, Marksmanship m, Vec3 eye, RandomSource random) {
        if (part != null && clear(eye, point(foe, part))) return point(foe, part);
        Set<Marksmanship.Part> sight = EnumSet.noneOf(Marksmanship.Part.class);
        for (Marksmanship.Part p : Marksmanship.Part.values()) if (clear(eye, point(foe, p))) sight.add(p);
        part = m.pick(sight, eye.distanceTo(foe.getEyePosition()), random);
        return part == null ? null : point(foe, part);
    }

    /** Whether it sees {@code point}: nothing solid between, nor thick smoke. */
    private boolean clear(Vec3 eye, Vec3 point) {
        return bandit.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit)).getType() == HitResult.Type.MISS
                && (!(bandit.level() instanceof net.minecraft.server.level.ServerLevel level) || dev.apoc.mobs.npc.Smoke.through(level, eye, point));
    }

    private boolean moving() {
        return bandit.getDeltaMovement().horizontalDistanceSqr() > 0.0009 || !bandit.getNavigation().isDone();
    }

    private void turn(Doing to, int left) {
        doing = to;
        this.left = left;
        if (to == Doing.NOTHING || to == Doing.RELOADING) {
            lastSniperAim = null;
            nextSniperHit = null;
            bandit.setLaser(null);
        }
        boolean up = to == Doing.RAISING || to == Doing.FIRING || to == Doing.WAITING;
        if (up == bandit.isAiming()) return;
        bandit.setAiming(up);
        gun.raise(bandit, up);
    }

    /** The middle of {@code part} of {@code body}, by height on its box. */
    public static Vec3 point(LivingEntity body, Marksmanship.Part part) {
        Vec3 feet = body.position();
        return new Vec3(feet.x, body.getBoundingBox().minY + body.getBbHeight() * part.height, feet.z);
    }

    /** Which way a shot from {@code from} at {@code at} goes: straying {@code spread} degrees to either side (half up and down). */
    public static Vec3 aim(Vec3 from, Vec3 at, double spread, RandomSource random) {
        Vec3 ahead = at.subtract(from).normalize();
        Vec3 right = Math.abs(ahead.y) > 0.99 ? new Vec3(1, 0, 0) : ahead.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(ahead);
        double far = Math.tan(spread * Mth.DEG_TO_RAD);
        return ahead.add(right.scale(random.nextGaussian() * far)).add(up.scale(random.nextGaussian() * far / 2)).normalize();
    }
}
