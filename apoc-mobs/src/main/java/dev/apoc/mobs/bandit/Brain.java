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
    public enum Intent { IDLE, ENGAGE, ADVANCE, COVER, SUPPRESS, SEARCH, RETREAT, MELEE }

    public static final int EVERY = 5;
    private static final double KEEP = 1.2;
    /** Within this, in blocks, one out of rounds closes to hit; further off it falls back. */
    private static final double CLOSE = 10;
    /** How long after losing sight of someone it may fire where they were (ticks), if it does. */
    private static final int SUPPRESS_FOR = 60;

    private final Bandit bandit;
    private Intent intent = Intent.IDLE;
    /** Until when (game time) it keeps someone it lost sight of down, if it chose to; and whom. */
    private long suppressUntil;
    private @Nullable LivingEntity lost;
    /** For tests: an intent held regardless, until the game time. */
    private @Nullable Intent forced;
    private long forcedUntil;

    Brain(Bandit bandit) {
        this.bandit = bandit;
    }

    public Intent intent() {
        return intent;
    }

    /** Every {@link #EVERY} ticks: what it is about now. Public for GameTests, which run it by hand. */
    public void think() {
        long now = bandit.level().getGameTime();
        if (forced != null && now < forcedUntil) {
            intent = forced;
            return;
        }
        forced = null;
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
            if (hands.pinned() || hands.reloading()) score.put(Intent.COVER, 0.95);
            if (!hands.armed()) score.put(Intent.MELEE, 0.8);
            else if (hands.outOfAmmo()) score.put(distance < CLOSE ? Intent.MELEE : Intent.RETREAT, 0.8);
            double range = bandit.tier().shooting().range();
            if (inSight && distance <= range) score.put(Intent.ENGAGE, 0.6);
            if (inSight && distance > range) score.put(Intent.ADVANCE, 0.5);
            if (!inSight) {
                if (lost != target) {
                    // It has just lost sight of them: it fires where they were, or goes to look.
                    lost = target;
                    suppressUntil = bandit.getRandom().nextFloat() < bandit.tier().shooting().blindFire() ? now + SUPPRESS_FOR : now;
                }
                if (now < suppressUntil && distance <= range && hands.armed() && !hands.outOfAmmo()) score.put(Intent.SUPPRESS, 0.55);
                score.put(Intent.SEARCH, 0.4);
            } else {
                lost = null;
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
    }

    /** For tests: be about {@code intent} for {@code ticks}, whatever else. */
    public void force(Intent intent, int ticks) {
        this.forced = intent;
        this.forcedUntil = bandit.level().getGameTime() + ticks;
        this.intent = intent;
    }
}
