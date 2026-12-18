package dev.apoc.mobs.bandit;

import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Smoke;
import dev.apoc.mobs.npc.Tactics;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a bandit is about (design doc, mobs: the first block of the creature AI, "四"): every {@link #EVERY} ticks each
 * thing it could do is scored by how things stand, and it does the best, what it is doing counting {@link #KEEP} times
 * as much (so it does not change its mind back and forth). Its goals each go on only while it is about theirs.
 */
public final class Brain {
    public enum Intent { IDLE, ENGAGE, ADVANCE, COVER, SUPPRESS, SEARCH, RETREAT, MELEE, FLANK, MAN }

    public static final int EVERY = 5;
    private static final double KEEP = 1.2;
    /** Within this, in blocks, one out of rounds closes to hit; further off it falls back. */
    private static final double CLOSE = 10;
    /** How long after losing sight of someone it may fire where they were (ticks), if it does. */
    private static final int SUPPRESS_FOR = 60;
    /** How often its squad's lead gives orders (ticks). */
    private static final int COMMAND_EVERY = 20;
    /** How much more going at them counts while its squad rushes them (a flashbang just went off), or it charges them. */
    private static final double RUSH = 0.4;
    /** How long (ticks) one that charges keeps on at them once it sees them again. */
    private static final int CHARGE_ON = 60;
    /** How far on (ticks, and blocks) it reckons one lost in smoke has gone the way they were going, at most. */
    private static final int GUESS_AHEAD = 30;
    private static final double GUESS_FURTHEST = 6;

    private final Bandit bandit;
    private Intent intent = Intent.IDLE;
    /** Until when (game time) it keeps someone it lost sight of down, if it chose to; and whom. */
    private long suppressUntil;
    private @Nullable LivingEntity lost;
    /** The last it had in its sight: only one it has seen does it lose sight of (one only told of, it goes to look for). */
    private @Nullable LivingEntity saw;
    /** When it lost sight of whom it is after (game time); -1 while in sight. */
    private long lostAt = -1;
    /** Until when its squad rushes them. */
    private long rushUntil;
    /** Its squad's flashbang on its way, if one is: they rush them once it has gone off; and when it was thrown. */
    private @Nullable Entity flash;
    private long flashThrown;
    /** Where and when it last saw whom it is after, and which way they were going (blocks a tick, level). */
    private @Nullable Vec3 sawAt;
    private long sawTick;
    private Vec3 sawGoing = Vec3.ZERO;
    /** Whether whom it is after is hidden from it by smoke, nothing solid between, as of its last thought. */
    private boolean smoked;
    /** Whether it fires into the smoke for now, and until when it keeps to that before trying again. */
    private boolean intoSmoke;
    private long smokeUntil;
    /** Its squad about it, as of its last thought; itself first of all. */
    private java.util.List<Bandit> squad;
    /** For tests: an intent held regardless, until the game time. */
    private @Nullable Intent forced;
    private long forcedUntil;

    Brain(Bandit bandit) {
        this.bandit = bandit;
        this.squad = java.util.List.of(bandit);
    }

    /** Its squad about it (itself among them), by entity id, as of its last thought. */
    public java.util.List<Bandit> squad() {
        return squad;
    }

    public Intent intent() {
        return intent;
    }

    /** For how long (ticks) it has not seen whom it is after; 0 while it sees them. */
    public long lostFor() {
        return lostAt < 0 ? 0 : bandit.level().getGameTime() - lostAt;
    }

    /** Its squad rushes them until {@code until} (game time). */
    void rush(long until) {
        rushUntil = Math.max(rushUntil, until);
    }

    /**
     * Its squad threw a flashbang ({@code thrown}): once it has gone off (it is gone from the world, not just out of a loaded
     * chunk), they rush them for {@link Throwing#RUSH_FOR}; till then they keep to what they were about.
     */
    void rushAfter(Entity thrown) {
        flash = thrown;
        flashThrown = bandit.level().getGameTime();
    }

    /** Whether its squad rushes them now (a flashbang of theirs has just gone off, or it charges). */
    public boolean rushing() {
        return bandit.level().getGameTime() < rushUntil;
    }

    /** Whether it charges whom it is after, of its own tactics ({@code rush}): quicker, as they say. */
    public boolean charging() {
        return bandit.tier().fighting().rushes() && bandit.level().getGameTime() < rushUntil;
    }

    /** Every {@link #EVERY} ticks: what it is about now. Public for GameTests, which run it by hand. */
    public void think() {
        long now = bandit.level().getGameTime();
        if (flash != null) {
            Entity.RemovalReason gone = flash.getRemovalReason();
            if (gone != null) {
                if (gone.shouldDestroy()) rush(now + Throwing.RUSH_FOR);
                flash = null;
            } else if (now - flashThrown > Throwing.LONGEST) {
                flash = null; // it never went off
            }
        }
        if (forced != null && now < forcedUntil) {
            intent = forced;
            return;
        }
        forced = null;
        squad = Squad.members(bandit);
        if (Squad.lead(bandit, squad) && (bandit.tickCount + bandit.getId()) % COMMAND_EVERY < EVERY) Squad.command(bandit, squad);
        Map<Intent, Double> score = new EnumMap<>(Intent.class);
        score.put(Intent.IDLE, 0.1);
        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        Tactics tactics = bandit.tier().fighting();
        Gunhand hands = bandit.hands();
        // On a fixed weapon, it stays on it till it has reason to leave ("六").
        Gunnery gunnery = bandit.gunnery();
        net.minecraft.core.BlockPos manning = null;
        dev.apoc.lib.service.FixedWeaponQuery.Weapon on = gunnery.manned();
        if (on != null) {
            if (gunnery.leaves(on, target, seen, tactics)) {
                gunnery.leave();
                intent = Intent.IDLE; // what it was about counts for nothing more now
            } else {
                manning = on.pos();
            }
        }
        if (manning != null) {
            intent = Intent.MAN;
            if (target != null && seen != null) {
                if (seen.inSight()) {
                    lost = null;
                    lostAt = -1;
                    saw = target;
                } else if (lostAt < 0 || lost != target) {
                    lostAt = now;
                    lost = target;
                }
            }
            return;
        }
        if (target == null || seen == null) {
            Awareness.Clue clue = bandit.awareness().clue();
            if (clue != null) score.put(Intent.SEARCH, 0.3);
            double guard = gunnery.guard(tactics);
            if (guard > 0) score.put(Intent.MAN, guard);
        } else {
            double man = gunnery.choose(target, seen, tactics);
            if (man > 0) score.put(Intent.MAN, man);
            double distance = bandit.position().distanceTo(seen.at());
            boolean inSight = seen.inSight(), hurt = bandit.getHealth() < bandit.getMaxHealth() * tactics.retreatBelow();
            if (hurt && distance < tactics.retreatTo()) score.put(Intent.RETREAT, 0.9);
            if (hands.pinned() || hands.reloading() || hands.waiting()) score.put(Intent.COVER, 0.95);
            Squad.Order order = bandit.order() != Squad.Order.NONE && bandit.orderTarget() == target && now < bandit.orderUntil() ? bandit.order() : Squad.Order.NONE;
            if (order == Squad.Order.FLANK && inSight) {
                bandit.flanked(); // round the side, it sees them: done
                order = Squad.Order.NONE;
            }
            if (order == Squad.Order.FLANK) score.put(Intent.FLANK, 0.75);
            // To hit them it goes at them only seeing them: out of its sight, it goes to look where they were.
            if (!hands.armed()) {
                if (inSight) score.put(Intent.MELEE, 0.8);
            } else if (hands.outOfAmmo()) {
                if (distance >= CLOSE) score.put(Intent.RETREAT, 0.8);
                else if (inSight) score.put(Intent.MELEE, 0.8);
            }
            double range = bandit.shooting().range();
            if (inSight && distance <= range) score.put(Intent.ENGAGE, 0.6);
            // A marksman who keeps his distance falls back from one who comes too near, and fights on from further off; seen
            // or not (behind his own smoke, say): rather than go to look for them.
            if (distance < tactics.keepOff()) score.merge(Intent.RETREAT, 0.85, Math::max);
            if (inSight && distance > range) score.put(Intent.ADVANCE, 0.5);
            if (!inSight) {
                if (lostAt < 0 || lost != target) lostAt = now;
                if (lost != target) {
                    // It has just lost sight of them: it fires where they were, or goes to look.
                    lost = target;
                    suppressUntil = saw == target && bandit.getRandom().nextFloat() < bandit.shooting().blindFire() ? now + SUPPRESS_FOR : now;
                    smokeUntil = now;
                }
                // Gone into smoke, or behind it: as ready as its tactics say, it fires where it reckons they are
                // (of its own only at one it saw; told to keep them down, at any; never into smoke, ready for none).
                smoked = bandit.awareness().smoked(target) || hiddenBySmoke(target, seen);
                if (smoked && now >= smokeUntil) {
                    intoSmoke = bandit.getRandom().nextFloat() < tactics.smokeFire();
                    smokeUntil = now + SUPPRESS_FOR;
                }
                double reach = bandit.position().distanceTo(guess(target, seen));
                boolean canFire = reach <= range && hands.armed() && !hands.outOfAmmo() && (!smoked || intoSmoke);
                if ((smoked && saw == target || now < suppressUntil) && canFire) score.put(Intent.SUPPRESS, 0.55);
                if (order == Squad.Order.SUPPRESS && canFire) score.put(Intent.SUPPRESS, 0.7); // while one goes round
                score.put(Intent.SEARCH, 0.4);
            } else {
                lost = null;
                lostAt = -1;
                Vec3 at = target.position();
                sawGoing = saw == target && sawAt != null && now > sawTick ? at.subtract(sawAt).scale(1.0 / (now - sawTick)).multiply(1, 0, 1) : Vec3.ZERO;
                saw = target;
                sawAt = at;
                sawTick = now;
                smoked = false;
            }
            // One that charges: one it has seen, hidden from it so long, it goes straight at, and on at once it sees them.
            if (tactics.rushes() && saw == target && !inSight && lostFor() >= tactics.rush() * 20) rush(now + CHARGE_ON);
            // One that keeps to a home goes after no one so far beyond it.
            BanditTier.Home home = bandit.hasRestriction() ? bandit.tier().home().orElse(null) : null;
            if (home != null && !home.within(bandit.getRestrictCenter(), seen.at())) {
                for (Intent going : new Intent[] {Intent.ADVANCE, Intent.SEARCH, Intent.FLANK}) score.remove(going);
                rushUntil = Math.min(rushUntil, now);
            } else if (now < rushUntil) {
                // A flashbang of theirs just went off, or it charges: they go at them, firing as they come.
                score.remove(Intent.SUPPRESS);
                if (inSight) score.put(Intent.ADVANCE, 0.5);
                for (Intent going : new Intent[] {Intent.ADVANCE, Intent.SEARCH, Intent.FLANK}) score.computeIfPresent(going, (k, v) -> v + RUSH);
            }
        }
        Intent best = Intent.IDLE;
        double most = -1;
        for (Map.Entry<Intent, Double> e : score.entrySet()) {
            double s = e.getValue() * (e.getKey() == intent ? KEEP : 1);
            if (s > most) {
                most = s;
                best = e.getKey();
            }
        }
        intent = best;
        if (best != Intent.MAN) gunnery.drop();
        if (target != null && !hands.reloading()) Throwing.consider(bandit, squad);
    }

    /** Whether where it last knew {@code foe} to be is hidden from it by smoke, with nothing solid between. */
    private boolean hiddenBySmoke(LivingEntity foe, Awareness.Sighting seen) {
        if (!(bandit.level() instanceof ServerLevel level)) return false;
        Vec3 eye = bandit.getEyePosition(), at = seen.at().add(0, foe.getBbHeight() * Marksmanship.Part.CHEST.height, 0);
        return level.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit)).getType() == HitResult.Type.MISS
                && !Smoke.through(level, eye, at);
    }

    /**
     * Where it reckons {@code foe}, out of its sight, is now: where it last saw or heard them; lost in smoke straight from
     * its sight, on the way they were going (up to {@link #GUESS_AHEAD} ticks, {@link #GUESS_FURTHEST} blocks).
     */
    public Vec3 guess(LivingEntity foe, Awareness.Sighting seen) {
        long seenAt = bandit.awareness().lastSeen(foe);
        if (!smoked || foe != saw || seen.tick() > seenAt) return seen.at(); // heard, or told, since
        long ahead = Math.min(GUESS_AHEAD, bandit.level().getGameTime() - seenAt);
        Vec3 on = sawGoing.scale(ahead);
        return seen.at().add(on.length() > GUESS_FURTHEST ? on.normalize().scale(GUESS_FURTHEST) : on);
    }

    /** Whether whom it is after is hidden from it by smoke, as of its last thought. */
    public boolean smoked() {
        return smoked;
    }

    /** For tests: be about {@code intent} for {@code ticks}, whatever else. */
    public void force(Intent intent, int ticks) {
        this.forced = intent;
        this.forcedUntil = bandit.level().getGameTime() + ticks;
        this.intent = intent;
    }
}
