package dev.apoc.mobs.bandit;

import dev.apoc.lib.service.FixedWeaponQuery;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Smoke;
import dev.apoc.mobs.npc.Tactics;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A bandit on a fixed weapon (design doc, mobs: the first block of the creature AI, "六"): which one to man and when,
 * firing from it, standing guard on it, leaving it. The weapons are apoc-facility's, through lib's
 * {@link FixedWeaponQuery}; without it there are none and none of this happens.
 *
 * <ul>
 *   <li><b>Going to one</b>, in a fight: one within {@link #NEAR} blocks, no further than {@link #PATH} to walk, working,
 *   unmanned, with rounds, not taken by another bandit (one each, of all of them, first come first served). What it is worth: 1 if it can hit them (they, or where they were
 *   last known to be, in its arc and reach) and its sights see them; 0.5 if only where they were last known is in its arc;
 *   a mortar 1 if anyone of the squad knows where they are and that is in its reach. Times its tactics' {@code emplacement},
 *   less what the walk there costs. Not while it is pinned down.</li>
 *   <li><b>Guard</b>: with nobody to fight, a weapon within {@link #GUARD} blocks of its home that is a post (half of
 *   them, by where they stand) has someone on it, looking along its arc.</li>
 *   <li><b>Firing</b>: aimed as it aims its own gun (its tactics' spread for that kind of weapon), a machine gun in
 *   bursts, the others a shot at a time, with a pause between. A grenade launcher not at one within
 *   {@link #GRENADE_SAFE} blocks; a recoilless rifle not with one of its own behind it. A mortar at where the squad
 *   knows them to be: the first shell within the tactics' {@code mortar_scatter} of that, and each after that, while
 *   they keep within {@code mortar_area} of the first place, times {@code mortar_shrink}, to {@code mortar_min}; never
 *   with one of its own within {@link #MORTAR_CLEAR} blocks of where it falls.</li>
 *   <li><b>Leaving</b>: out of rounds; hurt below its retreat line; whom it fights nearer than it can use the weapon
 *   on; or {@link #OUT_OF_ARC} ticks with them out of its arc (they went round).</li>
 * </ul>
 */
public final class Gunnery {
    /** How far (blocks) it looks for a weapon in a fight, and how far it walks to one at most. */
    public static final double NEAR = 24, PATH = 32;
    /** How far from its home (blocks) a weapon it stands guard on is. */
    static final double GUARD = 16;
    /** A weapon's worth: at most this (times its tactics' {@code emplacement}), less this a block it walks. */
    static final double WORTH = 0.85, WALK = 0.01;
    /** What standing guard counts for: more than being idle. */
    static final double GUARDING = 0.2;
    /** Suppressed this much, it does not go to one. */
    static final float PINNED = 0.5F;
    /** How long (ticks) none it can hit is in its arc before it leaves; how long it leaves one it could not take. */
    static final int OUT_OF_ARC = 100, GIVE_UP = 200;
    /** How long (ticks) after leaving a weapon it does not take it again. */
    static final int LEFT = 60;
    /** Whom it fights nearer its sights than this (blocks), it leaves the weapon to fight from its feet. */
    static final double TOO_CLOSE = 4;
    /** Within this (blocks) a grenade launcher is not used: its grenades would not go off. */
    static final double GRENADE_SAFE = 10;
    /** How far (blocks) behind a recoilless rifle its blast goes, and how wide (degrees either side). */
    static final double BACKBLAST = 5, BACKBLAST_WIDE = 35;
    /** No shell falls within this (blocks) of one of its own. */
    static final double MORTAR_CLEAR = 8;
    /** How far off (blocks) it looks along its arc, standing guard; how long (ticks) one sweep takes. */
    private static final double GUARD_LOOK = 20;
    private static final int GUARD_SWEEP = 160;

    private static @Nullable FixedWeaponQuery weapons;
    /** Who has taken which weapon (going to it, or on it): one each, of all bandits, first come first served. */
    private static final Map<GlobalPos, Bandit> TAKEN = new HashMap<>();
    /** Which weapons are guard posts: half of them, by where they stand. Tests put their own in place. */
    private static Predicate<BlockPos> post = pos -> (Mth.getSeed(pos) >>> 16 & 1) == 0;

    private final Bandit bandit;
    /** The weapon it is going to, or mans. */
    private @Nullable BlockPos chosen;
    /** Weapons it could not take, until when. */
    private final Map<BlockPos, Long> gaveUp = new HashMap<>();
    /** Since when (game time) whom it fights has been out of its weapon's arc; -1 for not. */
    private long outSince = -1;
    /** Firing: whether a burst (or shot) is on, its rounds, the weapon's rounds as it began, and until when it pauses. */
    private boolean firing;
    private int burst, startAmmo;
    private long pauseUntil;
    /** Where it is aimed this burst (a mortar's shell, fixed for the shot). */
    private @Nullable Vec3 shot;
    /**
     * A mortar: whom it has been ranging on, where its first shell at them was aimed, and how far off the last fell at
     * most; and the same for the shell now readied, which count only once it is fired.
     */
    private @Nullable LivingEntity ranging;
    private @Nullable Vec3 mortarFirst, readyFirst;
    private double scatter, readyScatter;

    Gunnery(Bandit bandit) {
        this.bandit = bandit;
    }

    /** The fixed weapons, as lib's {@link FixedWeaponQuery} has them. */
    static FixedWeaponQuery weapons() {
        if (weapons == null) weapons = FixedWeaponQuery.get();
        return weapons;
    }

    /** For tests: the weapons, in place of apoc-facility's; null for apoc-facility's. Returns what it replaced. */
    public static @Nullable FixedWeaponQuery setWeaponsForTests(@Nullable FixedWeaponQuery test) {
        FixedWeaponQuery was = weapons;
        weapons = test;
        return was;
    }

    /** For tests: which weapons are guard posts. Returns what it replaced, to put back. */
    public static Predicate<BlockPos> setPostsForTests(Predicate<BlockPos> test) {
        Predicate<BlockPos> was = post;
        post = test;
        return was;
    }

    /** The weapon it mans now; null for none. */
    public @Nullable FixedWeaponQuery.Weapon manned() {
        return weapons().manning(bandit);
    }

    /** The weapon it is going to or mans; null for none. */
    public @Nullable BlockPos chosen() {
        return chosen;
    }

    // --- choosing

    /**
     * In a fight with {@code target} (known as {@code seen}): what going to the best weapon about is worth (0 for none),
     * and that weapon chosen and taken for it from the rest of its squad.
     */
    double choose(LivingEntity target, Awareness.Sighting seen, Tactics tactics) {
        if (tactics.emplacement() <= 0 || bandit.awareness().suppression() >= PINNED || hurt(tactics)) return 0;
        long now = bandit.level().getGameTime();
        Vec3 at = point(target, seen.at());
        FixedWeaponQuery.Weapon best = null;
        double most = 0;
        for (FixedWeaponQuery.Weapon w : weapons().near((ServerLevel) bandit.level(), bandit.position(), NEAR)) {
            if (!free(w, now) || tooClose(w, target, seen)) continue;
            double walk = bandit.position().distanceTo(w.stand());
            if (walk > NEAR) continue;
            double worth = WORTH * tactics.emplacement() * worth(w, target, seen, at) - WALK * walk;
            if (worth > most) {
                most = worth;
                best = w;
            }
        }
        if (best == null) {
            drop();
            return 0;
        }
        // Whether it can walk there is found out only if it goes ({@link dev.apoc.mobs.bandit.ai.ManGoal}).
        take(best.pos());
        return most;
    }

    /** With nobody to fight: what standing guard is worth (0 for none), and the post chosen and taken for it. */
    double guard(Tactics tactics) {
        if (!bandit.hasRestriction() || hurt(tactics)) return 0;
        long now = bandit.level().getGameTime();
        Vec3 home = Vec3.atBottomCenterOf(bandit.getRestrictCenter());
        for (FixedWeaponQuery.Weapon w : weapons().near((ServerLevel) bandit.level(), home, GUARD)) {
            if (!post.test(w.pos()) || !free(w, now)) continue;
            take(w.pos());
            return GUARDING;
        }
        drop();
        return 0;
    }

    /** What {@code w} is worth against {@code target}, known as {@code seen}, last known at {@code at} (chest high). */
    private double worth(FixedWeaponQuery.Weapon w, LivingEntity target, Awareness.Sighting seen, Vec3 at) {
        if (w.kind().indirect) {
            Vec3 known = squadKnows(target);
            return known != null && w.covers(point(target, known)) ? 1 : 0;
        }
        if (!w.covers(at)) return 0;
        return seen.inSight() && sees(w, at) ? 1 : 0.5;
    }

    /** Whether {@code w} may be taken by it: working, nobody on it or going to it, rounds left, not given up on. */
    private boolean free(FixedWeaponQuery.Weapon w, long now) {
        if (w.manned() || w.ammo() <= 0) return false;
        Long until = gaveUp.get(w.pos());
        if (until != null && until > now) return false;
        Bandit by = TAKEN.get(GlobalPos.of(bandit.level().dimension(), w.pos()));
        return by == null || by == bandit || !by.isAlive() || by.isRemoved();
    }

    /**
     * A way to where the gunner of the weapon it has chosen stands, no longer than {@link #PATH}; null for none (and that
     * weapon given up for a while). Only once it goes there: working one out sets its navigation's destination.
     */
    public @Nullable Path way() {
        Vec3 stand = post();
        if (stand == null) return null;
        // Off its feet (just come into the world, in the air) no way is worked out at all: it tries again.
        if (!bandit.onGround() && !bandit.isInWater()) return null;
        Path path = bandit.getNavigation().createPath(BlockPos.containing(stand), 1);
        if (path == null || !path.canReach() || path.getNodeCount() > PATH) {
            giveUp(chosen);
            return null;
        }
        return path;
    }

    /** Below its retreat line: it neither goes to a weapon nor stays on one. */
    private boolean hurt(Tactics tactics) {
        return bandit.getHealth() < bandit.getMaxHealth() * tactics.retreatBelow();
    }

    /** Whether {@code target} is nearer {@code w}'s sights than it can be fired at from there. */
    private boolean tooClose(FixedWeaponQuery.Weapon w, LivingEntity target, Awareness.Sighting seen) {
        Vec3 at = point(target, known(w, target, seen));
        return at.subtract(w.sights()).horizontalDistance() < Math.max(TOO_CLOSE, w.minRange());
    }

    /** Where {@code target} is known to be, for {@code w}: a mortar's, where anyone of the squad last knew. */
    private Vec3 known(FixedWeaponQuery.Weapon w, LivingEntity target, Awareness.Sighting seen) {
        if (!w.kind().indirect) return seen.at();
        Vec3 squad = squadKnows(target);
        return squad != null ? squad : seen.at();
    }

    private void take(BlockPos pos) {
        if (!pos.equals(chosen)) {
            drop();
            chosen = pos;
        }
        release(bandit);
        TAKEN.put(GlobalPos.of(bandit.level().dimension(), pos.immutable()), bandit);
    }

    /** What {@code bandit} had taken is free again (it left the world, or is about something else). */
    static void release(Bandit bandit) {
        TAKEN.values().removeIf(b -> b == bandit);
    }

    /** The world is gone: nothing is taken. */
    static void clear() {
        TAKEN.clear();
    }

    /** It is not about a weapon: what it had chosen goes back to its squad, unless it mans it. */
    void drop() {
        if (chosen == null || manned() != null) return;
        release(bandit);
        chosen = null;
    }

    /** Where the gunner of the weapon it has chosen stands; null for none chosen, or the weapon is gone. */
    public @Nullable Vec3 post() {
        if (chosen == null) return null;
        FixedWeaponQuery.Weapon w = weapons().at((ServerLevel) bandit.level(), chosen);
        return w == null ? null : w.stand();
    }

    /** It takes the weapon it has chosen, standing by it; if it cannot, it gives that up for a while. Whether it mans it. */
    public boolean mount() {
        if (chosen == null) return false;
        if (weapons().man(bandit, chosen)) {
            bandit.getNavigation().stop();
            firing = false;
            outSince = -1;
            return true;
        }
        giveUp(chosen);
        return false;
    }

    /** It could not take {@code pos} (it got there and could not man it, or could not get there): not for a while. */
    public void giveUp(BlockPos pos) {
        gaveUp.put(pos.immutable(), bandit.level().getGameTime() + GIVE_UP);
        drop();
    }

    // --- staying on it, and leaving

    /** Manning {@code w}, with {@code target} known as {@code seen} (both null for nobody to fight): whether to leave it now. */
    boolean leaves(FixedWeaponQuery.Weapon w, @Nullable LivingEntity target, @Nullable Awareness.Sighting seen, Tactics tactics) {
        if (w.ammo() <= 0 || hurt(tactics)) return true;
        if (target == null || seen == null) {
            outSince = -1;
            return false;
        }
        if (tooClose(w, target, seen)) return true;
        Vec3 at = point(target, known(w, target, seen));
        long now = bandit.level().getGameTime();
        if (w.covers(at)) {
            outSince = -1;
            return false;
        }
        if (outSince < 0) outSince = now;
        return now - outSince >= OUT_OF_ARC;
    }

    /** It leaves its weapon. */
    void leave() {
        if (chosen != null) gaveUp.put(chosen, bandit.level().getGameTime() + LEFT);
        weapons().trigger(bandit, false);
        weapons().leave(bandit);
        firing = false;
        outSince = -1;
        ranging = null;
        mortarFirst = null;
        release(bandit);
        chosen = null;
    }

    // --- on it

    /** Each tick on its weapon: it looks along its arc, standing guard, or fires at whom it fights. */
    void tick() {
        FixedWeaponQuery.Weapon w = manned();
        if (w == null) {
            firing = false;
            return;
        }
        FixedWeaponQuery q = weapons();
        long now = bandit.level().getGameTime();
        LivingEntity target = bandit.getTarget();
        // A mortar needs no sight of whom it fires at: whom anyone of the squad is after will do.
        if (target == null && w.kind().indirect) target = squadTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        if (seen == null && target != null && w.kind().indirect && squadKnows(target) != null) {
            seen = new Awareness.Sighting(squadKnows(target), now, false, 0, true);
        }
        if (target == null || seen == null) {
            q.trigger(bandit, false);
            firing = false;
            double turn = Math.sin(now * Math.PI * 2 / GUARD_SWEEP) * w.arc() * 0.8 * Mth.DEG_TO_RAD;
            Vec3 along = new Vec3(w.facing().x * Math.cos(turn) - w.facing().z * Math.sin(turn), 0, w.facing().x * Math.sin(turn) + w.facing().z * Math.cos(turn));
            q.aim(bandit, w.sights().add(along.scale(GUARD_LOOK)));
            return;
        }
        Tactics tactics = bandit.tier().fighting();
        if (bandit.hands().pinned()) {
            // Pinned down it keeps its head down, on a weapon as on its feet.
            q.trigger(bandit, false);
            firing = false;
            shot = null;
            return;
        }
        if (!firing && now < pauseUntil) {
            q.trigger(bandit, false);
            Vec3 ready = aimAt(w, target, seen, tactics, false);
            if (ready != null) q.aim(bandit, ready);
            return;
        }
        Vec3 at = aimAt(w, target, seen, tactics, !firing);
        if (at == null || !q.aim(bandit, at)) {
            q.trigger(bandit, false);
            firing = false;
            shot = null;
            return;
        }
        if (!firing) {
            firing = true;
            startAmmo = w.ammo();
            burst = w.kind() == FixedWeaponQuery.Kind.MACHINE_GUN ? tactics.fixedWeapons().burst().sample(bandit.getRandom()) : 1;
        }
        if (startAmmo - w.ammo() >= burst || w.ammo() <= 0) {
            q.trigger(bandit, false);
            firing = false;
            if (w.kind().indirect && startAmmo > w.ammo()) {
                // The shell has gone: what it was readied with counts now, for the next.
                ranging = target;
                mortarFirst = readyFirst;
                scatter = readyScatter;
            }
            shot = null;
            pauseUntil = now + tactics.fixedWeapons().pause().sample(bandit.getRandom());
            return;
        }
        q.trigger(bandit, true);
    }

    /**
     * Where to aim at {@code target} this tick (null for not to fire): a direct weapon at them in its sights, strayed as
     * its tactics say; a mortar at where the squad knows them to be, scattered, fixed for the shot ({@code newShot}
     * picks the next shell's).
     */
    private @Nullable Vec3 aimAt(FixedWeaponQuery.Weapon w, LivingEntity target, Awareness.Sighting seen, Tactics tactics, boolean newShot) {
        RandomSource random = bandit.getRandom();
        if (w.kind().indirect) {
            Vec3 known = squadKnows(target);
            if (known == null) return null;
            if (!newShot && shot == null) return null; // between shells it waits for the next
            if (newShot) {
                // Nearer each shell while they keep to the place, from the first again at someone else or elsewhere.
                Tactics.Mortar m = tactics.fixedWeapons().mortar();
                if (ranging != target || mortarFirst == null || known.distanceTo(mortarFirst) > m.area()) {
                    readyFirst = known;
                    readyScatter = m.scatter();
                } else {
                    readyFirst = mortarFirst;
                    readyScatter = Math.max(m.least(), scatter * m.shrink());
                }
                double r = readyScatter * Math.sqrt(random.nextDouble()), a = random.nextDouble() * Math.PI * 2;
                shot = known.add(Math.cos(a) * r, 0, Math.sin(a) * r);
            }
            for (Bandit mate : bandit.level().getEntitiesOfClass(Bandit.class, new net.minecraft.world.phys.AABB(shot, shot).inflate(MORTAR_CLEAR))) {
                if (mate.distanceTo(bandit) > 0.1 && mate.position().distanceTo(shot) <= MORTAR_CLEAR) return null;
            }
            return shot;
        }
        Vec3 chest = point(target, seen.inSight() ? target.position() : seen.at());
        if (!seen.inSight() || !sees(w, chest)) return null;
        if (w.kind() == FixedWeaponQuery.Kind.GRENADE_LAUNCHER && chest.distanceTo(w.sights()) < GRENADE_SAFE) return null;
        if (w.kind() == FixedWeaponQuery.Kind.RECOILLESS_RIFLE && ownBehind(w, chest)) return null;
        Marksmanship m = bandit.tier().shooting();
        double spread = m.spread() * tactics.fixedWeapons().spread(w.kind()) * (seen.hard() ? m.obscured() : 1)
                * (bandit.getHealth() < bandit.getMaxHealth() / 2 ? m.wounded() : 1)
                * (1 + (m.suppressed() - 1) * Mth.clamp(bandit.awareness().suppression(), 0, 1));
        Vec3 along = Gunhand.aim(w.sights(), chest, spread, random);
        return w.sights().add(along.scale(chest.distanceTo(w.sights())));
    }

    /** Whether one of its own (a bandit) stands in the blast behind {@code w} fired at {@code at}. */
    private boolean ownBehind(FixedWeaponQuery.Weapon w, Vec3 at) {
        Vec3 back = w.sights().subtract(at).normalize();
        for (Bandit mate : bandit.level().getEntitiesOfClass(Bandit.class, new net.minecraft.world.phys.AABB(w.sights(), w.sights()).inflate(BACKBLAST))) {
            if (mate == bandit) continue;
            Vec3 to = mate.position().add(0, mate.getBbHeight() / 2, 0).subtract(w.sights());
            double far = to.length();
            if (far <= BACKBLAST && far > 1.0e-3 && to.normalize().dot(back) >= Math.cos(BACKBLAST_WIDE * Mth.DEG_TO_RAD)) return true;
        }
        return false;
    }

    /** Whether {@code w}'s sights see {@code at}: nothing solid between, nor thick smoke. */
    private boolean sees(FixedWeaponQuery.Weapon w, Vec3 at) {
        ServerLevel level = (ServerLevel) bandit.level();
        return level.clip(new ClipContext(w.sights(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit)).getType() == HitResult.Type.MISS
                && Smoke.through(level, w.sights(), at);
    }

    /** Whom anyone of its squad is after and knows where they are; null for nobody. */
    private @Nullable LivingEntity squadTarget() {
        for (Bandit mate : bandit.brain().squad()) {
            LivingEntity t = mate.getTarget();
            if (t != null && t.isAlive() && mate.awareness().of(t) != null) return t;
        }
        return null;
    }

    /** For tests: how far off a mortar's next shell may fall, as last fired. */
    public double mortarScatter() {
        return scatter;
    }

    /** Where anyone of its squad (itself first) last knew {@code target} to be, the latest of them; null for nobody. */
    private @Nullable Vec3 squadKnows(LivingEntity target) {
        Awareness.Sighting latest = bandit.awareness().of(target);
        for (Bandit mate : bandit.brain().squad()) {
            Awareness.Sighting s = mate.awareness().of(target);
            if (s != null && (latest == null || s.tick() > latest.tick())) latest = s;
        }
        return latest == null ? null : latest.at();
    }

    /** {@code feet} raised to {@code target}'s chest. */
    private static Vec3 point(LivingEntity target, Vec3 feet) {
        return feet.add(0, target.getBbHeight() * Marksmanship.Part.CHEST.height, 0);
    }
}
