package dev.apoc.mobs.bandit;

import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Tactics;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;

/**
 * What a bandit is about (design doc, mobs: the first block of the creature AI, "四"): every {@link #EVERY} ticks each
 * thing it could do is scored by how things stand, and it does the best, what it is doing counting {@link #KEEP} times
 * as much (so it does not change its mind back and forth). Its goals each go on only while it is about theirs.
 */
public final class Brain {
    public enum Intent { IDLE, ENGAGE, ADVANCE, COVER, SUPPRESS, SEARCH, RETREAT, MELEE, FLANK }

    public static final int EVERY = 5;
    private static final double KEEP = 1.2;
    /** Within this, in blocks, one out of rounds closes to hit; further off it falls back. */
    private static final double CLOSE = 10;
    /** How long after losing sight of someone it may fire where they were (ticks), if it does. */
    private static final int SUPPRESS_FOR = 60;
    /** How often its squad's lead gives orders (ticks). */
    private static final int COMMAND_EVERY = 20;
    /** How much more going at them counts while its squad rushes them (a flashbang just went off). */
    private static final double RUSH = 0.4;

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

    /** Every {@link #EVERY} ticks: what it is about now. Public for GameTests, which run it by hand. */
    public void think() {
        long now = bandit.level().getGameTime();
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
        if (target == null || seen == null) {
            Awareness.Clue clue = bandit.awareness().clue();
            if (clue != null) score.put(Intent.SEARCH, 0.3);
        } else {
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
            double range = bandit.tier().shooting().range();
            if (inSight && distance <= range) score.put(Intent.ENGAGE, 0.6);
            if (inSight && distance > range) score.put(Intent.ADVANCE, 0.5);
            if (!inSight) {
                if (lostAt < 0 || lost != target) lostAt = now;
                if (lost != target) {
                    // It has just lost sight of them: it fires where they were, or goes to look.
                    lost = target;
                    suppressUntil = saw == target && bandit.getRandom().nextFloat() < bandit.tier().shooting().blindFire() ? now + SUPPRESS_FOR : now;
                }
                boolean canFire = distance <= range && hands.armed() && !hands.outOfAmmo();
                if (now < suppressUntil && canFire) score.put(Intent.SUPPRESS, 0.55);
                if (order == Squad.Order.SUPPRESS && canFire) score.put(Intent.SUPPRESS, 0.7); // while one goes round
                score.put(Intent.SEARCH, 0.4);
            } else {
                lost = null;
                lostAt = -1;
                saw = target;
            }
            if (now < rushUntil) {
                // A flashbang of theirs just went off: they go at them, firing as they come.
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
        if (target != null && !hands.reloading()) Throwing.consider(bandit, squad);
    }

    /** For tests: be about {@code intent} for {@code ticks}, whatever else. */
    public void force(Intent intent, int ticks) {
        this.forced = intent;
        this.forcedUntil = bandit.level().getGameTime() + ticks;
        this.intent = intent;
    }
}
