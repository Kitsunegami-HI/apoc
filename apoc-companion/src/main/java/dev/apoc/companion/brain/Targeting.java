package dev.apoc.companion.brain;

import dev.apoc.companion.character.Specialty;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;

/**
 * Whom each companion fires at, handed out by the squad brain (the squad AI plan, 六: 挑敌人):
 * <ol>
 *   <li>one marked for focus: everyone it is marked for, on it;</li>
 *   <li>first what threatens a player most: the infected close to one, bandits shooting at one;</li>
 *   <li>then by weapon and specialty: the marksman takes those far off and their marksmen, shotguns and submachine guns
 *   the rushers close by, the machine gun the busiest direction;</li>
 *   <li>spread out: each more on one counts for less, much less on one of the plain infected, so that no three are on one
 *   weak one while another is left alone.</li>
 * </ol>
 * One at a time, the best of what is left goes, so the threats are covered before any doubling up; the one she is on
 * counts a little more for her. Those reloading or out of rounds get none: what they were on goes to the others.
 */
public final class Targeting {
    /** An infected this near a player threatens him (blocks). */
    static final double NEAR_PLAYER = 6;
    /** Far off, for a marksman; close, for a shotgun (blocks). */
    static final double FAR = 30, CLOSE = 15;
    /** What each more on one is worth, for a plain infected and for the rest. */
    static final double[] WEAK_SHARE = {1, 0.15, 0.03, 0.01}, SHARE = {1, 0.55, 0.3, 0.15};
    /** How much more the one she is on counts; how much more one counts whose shooter is reloading (handed to another). */
    static final double KEEP = 0.3, HANDED_OVER = 0.5;

    /** A companion who may be given one: who, where, her weapon and specialty, whom she is on now, and whether she can fire at all. */
    public record Shooter(UUID id, Vec3 at, WeaponClass weapon, Specialty specialty, @Nullable UUID current, boolean able) {}

    /**
     * An enemy known: who, where, its kind; whether it is a plain weak one, fights from afar, is a marksman of theirs; how far
     * the nearest squad player is; whether it is after a squad player (shooting at him, or one of the infected on him); how
     * many others of them are near it; whether one who was on it is reloading (it is handed to another).
     */
    public record Foe(UUID id, Vec3 at, Threats.Kind kind, boolean weak, boolean shoots, boolean marksman, double toPlayer, boolean onPlayer,
                      int crowd, boolean handedOver) {}

    private Targeting() {}

    /**
     * Who fires at whom: each able shooter to one of {@code foes}, or none if there are none. {@code focus} is the one each
     * is to focus on, by her id (none for no mark).
     */
    public static Map<UUID, UUID> assign(List<Shooter> shooters, List<Foe> foes, Map<UUID, UUID> focus) {
        Map<UUID, UUID> out = new LinkedHashMap<>();
        if (foes.isEmpty()) return out;
        Map<UUID, Integer> on = new HashMap<>();
        List<Shooter> left = new ArrayList<>();
        for (Shooter s : shooters) {
            if (!s.able()) continue;
            UUID marked = focus.get(s.id());
            if (marked != null && foes.stream().anyMatch(f -> f.id().equals(marked))) {
                out.put(s.id(), marked);
                on.merge(marked, 1, Integer::sum);
            } else {
                left.add(s);
            }
        }
        while (!left.isEmpty()) {
            Shooter bestShooter = null;
            Foe bestFoe = null;
            double most = Double.NEGATIVE_INFINITY;
            for (Shooter s : left) {
                for (Foe f : foes) {
                    double v = value(s, f, on.getOrDefault(f.id(), 0));
                    if (v > most) {
                        most = v;
                        bestShooter = s;
                        bestFoe = f;
                    }
                }
            }
            out.put(bestShooter.id(), bestFoe.id());
            on.merge(bestFoe.id(), 1, Integer::sum);
            left.remove(bestShooter);
        }
        return out;
    }

    /** What {@code s} going at {@code f} is worth, with {@code already} on it. */
    static double value(Shooter s, Foe f, int already) {
        double[] share = f.weak() ? WEAK_SHARE : SHARE;
        double v = danger(f) * share[Math.min(already, share.length - 1)] + fit(s, f);
        return v + (f.id().equals(s.current()) ? KEEP : 0);
    }

    /** How much {@code f} matters: after a player most of all, then the infected close to one, then those that shoot. */
    static double danger(Foe f) {
        double d = 1;
        if (f.onPlayer()) d += 3;
        if (f.toPlayer() <= NEAR_PLAYER && !f.shoots()) d += 2 * (1 - f.toPlayer() / NEAR_PLAYER) + 0.5;
        if (f.shoots()) d += 0.6;
        if (f.kind() == Threats.Kind.ELITE || f.kind() == Threats.Kind.BOSS) d += 0.5;
        if (f.handedOver()) d += HANDED_OVER;
        return d;
    }

    /** How well {@code s} suits {@code f}: by her weapon and specialty, and how near. */
    static double fit(Shooter s, Foe f) {
        double d = s.at().distanceTo(f.at()), v = -0.01 * d;
        boolean marksman = s.weapon() == WeaponClass.MARKSMAN || s.specialty() == Specialty.MARKSMAN;
        boolean close = s.weapon() == WeaponClass.SHOTGUN || s.weapon() == WeaponClass.SMG || s.weapon() == WeaponClass.PISTOL;
        boolean support = s.weapon() == WeaponClass.MG || s.specialty() == Specialty.SUPPORT;
        if (marksman) {
            if (d >= FAR) v += 0.8;
            if (f.marksman()) v += 0.9;
            if (d < 10) v -= 0.4;
        }
        if (close || s.specialty() == Specialty.ASSAULT) {
            if (d <= CLOSE) v += close ? 0.8 : 0.4;
            if (d > FAR) v -= 0.5;
        }
        if (support) v += 0.25 * Math.min(4, f.crowd());
        if (s.weapon() == WeaponClass.RIFLE && d >= s.weapon().near && d <= s.weapon().far) v += 0.2;
        return v;
    }
}
