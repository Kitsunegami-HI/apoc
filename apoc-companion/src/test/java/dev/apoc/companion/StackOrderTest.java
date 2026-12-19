package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.StackOrder;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Specialty;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The order of a stack on a door ({@link StackOrder}): assault, shotguns and submachine guns first; the breacher by the door;
 * the medic last; a marksman's rifle or a machine gun last, or outside with two others going in; the player's place
 * skipped, the rest filled in order.
 */
class StackOrderTest {
    private static StackOrder.Member m(int id, Specialty s, WeaponClass w) {
        return new StackOrder.Member(new UUID(0, id), s, w);
    }

    private static UUID id(int id) {
        return new UUID(0, id);
    }

    @Test
    void assaultAndShortGunsFirstTheMedicLast() {
        StackOrder.Lineup l = StackOrder.of(List.of(
                m(1, Specialty.MEDIC, WeaponClass.SMG),
                m(2, Specialty.SUPPORT, WeaponClass.RIFLE),
                m(3, Specialty.ASSAULT, WeaponClass.SHOTGUN)));
        assertEquals(List.of(id(3), id(2), id(1)), l.in());
        assertTrue(l.outside().isEmpty());
    }

    @Test
    void theBreacherIsByTheDoor() {
        StackOrder.Lineup l = StackOrder.of(List.of(
                m(1, Specialty.MEDIC, WeaponClass.RIFLE),
                m(2, Specialty.BREACHER, WeaponClass.RIFLE),
                m(3, Specialty.SUPPORT, WeaponClass.SMG),
                m(4, Specialty.ASSAULT, WeaponClass.SMG)));
        assertEquals(id(4), l.in().getFirst(), "assault first");
        assertEquals(id(2), l.in().get(1), "the breacher next, by the door");
        assertEquals(id(1), l.in().getLast(), "the medic last");
    }

    @Test
    void theGunMattersAsWellAsTheSpecialty() {
        assertTrue(StackOrder.rank(Specialty.SUPPORT, WeaponClass.SHOTGUN) > StackOrder.rank(Specialty.SUPPORT, WeaponClass.RIFLE));
        assertTrue(StackOrder.rank(Specialty.ASSAULT, WeaponClass.MARKSMAN) < StackOrder.rank(Specialty.MEDIC, WeaponClass.RIFLE),
                "a marksman's rifle goes in after the medic, whoever holds it");
    }

    @Test
    void longGunsLastOrOutsideWithTwoOthersGoingIn() {
        StackOrder.Lineup two = StackOrder.of(List.of(m(1, Specialty.MARKSMAN, WeaponClass.MARKSMAN), m(2, Specialty.ASSAULT, WeaponClass.SMG)));
        assertEquals(List.of(id(2), id(1)), two.in(), "too few to leave one out: last");
        assertTrue(two.outside().isEmpty());

        StackOrder.Lineup four = StackOrder.of(List.of(
                m(1, Specialty.MARKSMAN, WeaponClass.MARKSMAN),
                m(2, Specialty.ASSAULT, WeaponClass.SMG),
                m(3, Specialty.SUPPORT, WeaponClass.MG),
                m(4, Specialty.MEDIC, WeaponClass.PISTOL)));
        assertEquals(List.of(id(2), id(4)), four.in());
        assertEquals(List.of(id(3), id(1)), four.outside(), "the machine gunner and the marksman cover the approach");

        StackOrder.Lineup three = StackOrder.of(List.of(
                m(1, Specialty.SUPPORT, WeaponClass.MG),
                m(2, Specialty.ASSAULT, WeaponClass.SMG),
                m(3, Specialty.MARKSMAN, WeaponClass.MARKSMAN)));
        assertEquals(List.of(id(2), id(1)), three.in(), "one out, two in");
        assertEquals(List.of(id(3)), three.outside());
    }

    @Test
    void theSameRankKeepsItsOrder() {
        List<StackOrder.Member> a = List.of(m(7, Specialty.ASSAULT, WeaponClass.RIFLE), m(5, Specialty.ASSAULT, WeaponClass.RIFLE));
        assertEquals(StackOrder.of(a).in(), StackOrder.of(a.reversed()).in());
        assertEquals(id(5), StackOrder.of(a).in().getFirst());
    }

    @Test
    void thePlayersPlaceIsSkipped() {
        assertArrayEquals(new int[] {0, 1, 2}, StackOrder.places(3, new boolean[] {false, false, false, false}));
        assertArrayEquals(new int[] {1, 2, 3}, StackOrder.places(3, new boolean[] {true, false, false, false}), "he stands first by the door");
        assertArrayEquals(new int[] {0, 2, 3}, StackOrder.places(3, new boolean[] {false, true, false, false}));
        assertArrayEquals(new int[] {1, -1}, StackOrder.places(2, new boolean[] {true, false}), "too few places: the last has none");
    }
}
