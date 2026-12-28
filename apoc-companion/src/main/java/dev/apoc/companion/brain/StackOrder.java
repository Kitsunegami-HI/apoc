package dev.apoc.companion.brain;

import dev.apoc.companion.character.Specialty;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Who goes where in a stack on a door, and in what order they go in (the squad AI plan, 七: 贴门的顺序看擅长和枪): assault,
 * shotguns and submachine guns first; the breacher by the door; the medic last; a marksman's rifle or a machine gun, poor
 * indoors, last, or, with two others to go in, left outside covering the way they came. Pure: the brain lays it on the
 * spots by the door.
 */
public final class StackOrder {
    /** How many others must go in for a long gun to stay outside. */
    static final int OUTSIDE_WITH = 2;

    /** One in the stack: who, what she is good at, what she holds. */
    public record Member(UUID id, Specialty specialty, WeaponClass weapon) {}

    /**
     * The order they go in, and who stays out: {@code in} from the first through the door to the last; {@code outside}
     * covering the approach.
     */
    public record Lineup(List<UUID> in, List<UUID> outside) {}

    private StackOrder() {}

    /** How near the door she belongs: the higher, the nearer, and the sooner in. */
    public static double rank(Specialty specialty, WeaponClass weapon) {
        double by = switch (specialty) {
            case ASSAULT -> 1.0;
            case BREACHER -> 0.9;
            case RECLAIMER -> 0.43;
            case SCOUT -> 0.7;
            case SUPPORT -> 0.5;
            case MARKSMAN -> 0.3;
            case MEDIC -> 0.15;
        };
        return by + switch (weapon) {
            case SHOTGUN, SMG -> 0.5;
            case PISTOL -> 0.3;
            case RIFLE, NONE -> 0.2;
            case LAUNCHER -> 0.05;
            case MARKSMAN, MG -> -1.0;
        };
    }

    /** Whether she holds a gun poor indoors: a marksman's rifle or a machine gun. */
    public static boolean longGun(WeaponClass weapon) {
        return weapon == WeaponClass.MARKSMAN || weapon == WeaponClass.MG;
    }

    /**
     * The lineup of {@code members}: by {@link #rank}, the same rank by id (so it holds from one round to the next); then,
     * of those with a long gun at the back, as many stay outside as leaves {@link #OUTSIDE_WITH} going in at least, the last
     * first.
     */
    public static Lineup of(List<Member> members) {
        List<Member> sorted = new ArrayList<>(members);
        sorted.sort(Comparator.comparingDouble((Member m) -> -rank(m.specialty(), m.weapon())).thenComparing(Member::id));
        List<UUID> in = new ArrayList<>(), outside = new ArrayList<>();
        for (Member m : sorted) in.add(m.id());
        for (int i = sorted.size() - 1; i >= 0 && in.size() > OUTSIDE_WITH; i--) {
            Member m = sorted.get(i);
            if (!longGun(m.weapon())) break;
            in.remove(m.id());
            outside.addFirst(m.id());
        }
        return new Lineup(List.copyOf(in), List.copyOf(outside));
    }

    /**
     * Which of the stack's places each of the lineup takes: the places in order from the door ({@code taken[i]}: a player
     * stands in place {@code i}), skipped where a player stands; the first in gets the first free place, and so on. The
     * place of each, by her index in {@code in}; -1 when there are too few.
     */
    public static int[] places(int count, boolean[] taken) {
        int[] out = new int[count];
        int next = 0;
        for (int i = 0; i < count; i++) {
            while (next < taken.length && taken[next]) next++;
            out[i] = next < taken.length ? next++ : -1;
        }
        return out;
    }
}
