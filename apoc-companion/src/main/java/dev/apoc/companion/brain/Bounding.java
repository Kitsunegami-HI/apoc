package dev.apoc.companion.brain;

import dev.apoc.companion.character.Specialty;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * A retreat under fire, by bounds (the squad AI plan, 六: 撤退): half of them keep the enemy down while the other half
 * move back to the next cover, then they swap, until all are back at the point. The machine gunner and the marksman keep
 * them down first; those with close weapons move first. Alone, she moves and then keeps them down by turns.
 */
public final class Bounding {
    /** How far back each bound goes (blocks), at most; within this of the point, the bound ends on it. */
    public static final double STEP = 8;
    /** How far apart side to side those moving together go (blocks). */
    static final double SIDE = 3.5;
    /** How long a bound may take before the next begins all the same (ticks); how long one alone keeps them down between hers. */
    public static final int LONGEST = 140, ALONE_COVER = 40;
    /** Within this of where she was sent (blocks), she is there: she takes cover within three of it. */
    public static final double THERE = 3.5;

    /** Who: her id, weapon and specialty. */
    public record Member(UUID id, WeaponClass weapon, Specialty specialty) {}

    private Bounding() {}

    /** How much {@code m} is for keeping them down: a machine gun or a marksman's rifle most, a close weapon least. */
    static double suppresses(Member m) {
        double v = switch (m.weapon()) {
            case MG -> 3;
            case MARKSMAN -> 2.5;
            case RIFLE, LAUNCHER -> 1.5;
            case PISTOL, SMG, SHOTGUN -> 0;
            case NONE -> -1;
        };
        if (m.specialty() == Specialty.SUPPORT || m.specialty() == Specialty.MARKSMAN) v += 1;
        return v;
    }

    /** Splits {@code members} in two: those who keep them down first, and those who move first (the larger half, for an odd number). */
    public static List<List<UUID>> split(List<Member> members) {
        List<Member> sorted = new ArrayList<>(members);
        sorted.sort(Comparator.comparingDouble((Member m) -> -suppresses(m)).thenComparing(Member::id));
        List<UUID> cover = new ArrayList<>(), move = new ArrayList<>();
        int covering = members.size() / 2;
        for (int i = 0; i < sorted.size(); i++) (i < covering ? cover : move).add(sorted.get(i).id());
        return List.of(cover, move);
    }

    /**
     * Where those moving in a bound go: {@link #STEP} back from {@code from} toward {@code to} (no further than it), spread
     * side to side, one each.
     */
    public static List<Vec3> spots(Vec3 from, Vec3 to, int count) {
        Vec3 way = new Vec3(to.x - from.x, 0, to.z - from.z);
        double d = way.length();
        Vec3 dir = d < 1e-6 ? new Vec3(0, 0, 1) : way.scale(1 / d);
        Vec3 at = d <= STEP ? to : from.add(dir.scale(STEP));
        Vec3 side = Formation.right(dir);
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double off = (i - (count - 1) / 2.0) * SIDE;
            out.add(at.add(side.scale(off)));
        }
        return out;
    }
}
