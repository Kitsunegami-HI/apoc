package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.Assign;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Formation.Ground;
import dev.apoc.companion.brain.Formation.Pace;
import dev.apoc.companion.brain.Formation.Slot;
import dev.apoc.companion.brain.SlotKind;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Specialty;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The formations (the squad AI plan, 五) by their numbers: the shape on each ground, drawn in and spread out by how he
 * goes; who fits which place by what she is good at and her gun (三), what she is good at winning; places handed out to a
 * few companions at once; the ring at a halt; the frame of the way he goes.
 */
class FormationTest {
    private static Slot of(List<Slot> slots, SlotKind kind) {
        return slots.stream().filter(s -> s.kind() == kind).findFirst().orElseThrow();
    }

    @Test
    void openGroundIsAStaggeredWedge() {
        List<Slot> slots = Formation.slots(Ground.OPEN, 3, Pace.NORMAL, WeaponClass.RIFLE, true);
        Slot forward = of(slots, SlotKind.FORWARD), wide = of(slots, SlotKind.WIDE);
        assertTrue(Math.abs(forward.right()) >= 4 && Math.abs(forward.right()) <= 6 && forward.back() > 0, "the forward flank is not 4-6 out, a little behind: " + forward);
        assertTrue(Math.abs(wide.right()) >= 4 && Math.abs(wide.right()) <= 6.5 && wide.back() > 0, "the wide flank is not out to the side: " + wide);
        assertTrue(Math.signum(forward.right()) != Math.signum(wide.right()), "both flanks on one side");
        assertTrue(wide.right() > 0, "the wide flank is not on the wider side");
        assertTrue(of(slots, SlotKind.REAR_GUARD).sector() == 180, "the rear guard does not watch behind");
        assertTrue(of(slots, SlotKind.REAR_HIGH).back() > of(slots, SlotKind.REAR_GUARD).back() && of(slots, SlotKind.REAR_HIGH).high(),
                "the marksman's place is not furthest back and high");
        assertTrue(of(slots, SlotKind.CLOSE).distance() < 3, "the medic's place is not close to him");
        assertTrue(Math.signum(forward.sector()) == Math.signum(forward.right()) && Math.signum(wide.sector()) == Math.signum(wide.right()),
                "a flank does not watch its own side");
    }

    @Test
    void aNarrowWayIsAFile() {
        List<Slot> slots = Formation.slots(Ground.NARROW, 4, Pace.NORMAL, WeaponClass.RIFLE, true);
        assertEquals(4, slots.size());
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            assertTrue(Math.abs(s.right()) <= 1, "a file is not narrow: " + s);
            if (i > 0) {
                double gap = s.back() - slots.get(i - 1).back();
                assertTrue(gap >= 2 && gap <= 3, "not 2-3 apart: " + gap);
                assertTrue(Math.signum(s.right()) != Math.signum(slots.get(i - 1).right()), "the sides do not alternate");
            }
        }
        assertEquals(SlotKind.REAR_GUARD, slots.getLast().kind());
        assertEquals(180, slots.getLast().sector(), "the last of the file does not watch behind");
        assertEquals(List.of(SlotKind.CLOSE), Formation.slots(Ground.NARROW, 1, Pace.NORMAL, WeaponClass.RIFLE, true).stream().map(Slot::kind).toList());
    }

    @Test
    void indoorsIsCloseBehindWithOneOnTheRear() {
        List<Slot> slots = Formation.slots(Ground.INDOOR, 3, Pace.NORMAL, WeaponClass.RIFLE, true);
        assertEquals(3, slots.size());
        for (Slot s : slots) assertTrue(s.distance() <= 3.5 && s.back() > 0, "not close behind him: " + s);
        assertEquals(1, slots.stream().filter(s -> s.sector() == 180).count(), "not one watching the rear");
    }

    @Test
    void howHeGoesDrawsThemInOrSpreadsThemOut() {
        double normal = far(Formation.slots(Ground.OPEN, 3, Pace.NORMAL, WeaponClass.RIFLE, true));
        double aiming = far(Formation.slots(Ground.OPEN, 3, Pace.AIMING, WeaponClass.RIFLE, true));
        double sprinting = far(Formation.slots(Ground.OPEN, 3, Pace.SPRINTING, WeaponClass.RIFLE, true));
        double regroup = far(Formation.slots(Ground.OPEN, 3, Pace.REGROUP, WeaponClass.RIFLE, true));
        assertTrue(aiming < normal && normal < sprinting && regroup < aiming, "aiming " + aiming + ", normal " + normal + ", sprinting " + sprinting + ", regroup " + regroup);
        for (Slot s : Formation.slots(Ground.OPEN, 3, Pace.REGROUP, WeaponClass.RIFLE, true)) assertTrue(s.distance() >= 1.5 - 1e-6, "regrouped onto him: " + s);
        for (Slot s : Formation.slots(Ground.OPEN, 3, Pace.AIMING, WeaponClass.RIFLE, true)) {
            if (s.kind().flank()) assertEquals(90, Math.abs(s.sector()), "aiming, a flank does not watch the side");
        }
        // His own gun: a marksman's draws them in; a shotgun has them further behind.
        assertTrue(far(Formation.slots(Ground.OPEN, 3, Pace.NORMAL, WeaponClass.MARKSMAN, true)) < normal);
        assertTrue(of(Formation.slots(Ground.OPEN, 3, Pace.NORMAL, WeaponClass.SHOTGUN, true), SlotKind.CLOSE).back()
                > of(Formation.slots(Ground.OPEN, 3, Pace.NORMAL, WeaponClass.RIFLE, true), SlotKind.CLOSE).back());
    }

    private static double far(List<Slot> slots) {
        return slots.stream().mapToDouble(Slot::distance).max().orElse(0);
    }

    /** The best place for one alone, by what she is good at and her gun. */
    private static SlotKind best(Specialty s, WeaponClass w) {
        SlotKind best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (SlotKind k : SlotKind.values()) {
            double f = Formation.fit(s, w, 0.5F, k);
            if (f > most) {
                most = f;
                best = k;
            }
        }
        return best;
    }

    @Test
    void whatSheIsGoodAtPicksHerPlace() {
        assertEquals(SlotKind.CLOSE, best(Specialty.MEDIC, WeaponClass.SMG), "Kotoba with her MP5 is not close to him");
        assertEquals(SlotKind.FORWARD, best(Specialty.ASSAULT, WeaponClass.RIFLE));
        assertEquals(SlotKind.REAR_HIGH, best(Specialty.MARKSMAN, WeaponClass.RIFLE));
        assertEquals(SlotKind.WIDE, best(Specialty.SUPPORT, WeaponClass.RIFLE));
        // The two pull apart: what she is good at decides her part (the lead).
        assertEquals(SlotKind.CLOSE, best(Specialty.MEDIC, WeaponClass.MARKSMAN), "a medic with a sniper rifle left the middle");
        assertEquals(SlotKind.FORWARD, best(Specialty.ASSAULT, WeaponClass.MARKSMAN));
    }

    @Test
    void herGunPicksHerPlaceWhereWhatSheIsGoodAtDoesNot() {
        // No part of the formation is a breacher's own.
        assertEquals(SlotKind.REAR_HIGH, best(Specialty.BREACHER, WeaponClass.MARKSMAN));
        assertEquals(SlotKind.FORWARD, best(Specialty.BREACHER, WeaponClass.SHOTGUN));
        assertEquals(SlotKind.FORWARD, best(Specialty.BREACHER, WeaponClass.SMG));
        assertEquals(SlotKind.WIDE, best(Specialty.BREACHER, WeaponClass.MG));
        assertEquals(SlotKind.REAR_GUARD, best(Specialty.BREACHER, WeaponClass.RIFLE), "a rifle is not the rear guard");
        assertEquals(SlotKind.REAR_GUARD, best(Specialty.BREACHER, WeaponClass.LAUNCHER));
    }

    @Test
    void herGunPicksThePointInHerPlace() {
        Slot close = of(Formation.slots(Ground.OPEN, 1, Pace.NORMAL, WeaponClass.RIFLE, true), SlotKind.CLOSE);
        Slot sniper = Formation.place(close, WeaponClass.MARKSMAN), shotgun = Formation.place(close, WeaponClass.SHOTGUN);
        assertTrue(sniper.back() > close.back() && sniper.high(), "a marksman's gun does not put her further back and high: " + sniper);
        assertTrue(shotgun.back() < close.back(), "a shotgun does not put her to the front of her place: " + shotgun);
        assertEquals(close.kind(), sniper.kind());
    }

    /** Places handed out to two at once (the brain's way: the fits into {@link Assign}). */
    private static int[] handOut(List<Slot> slots, Specialty[] s, WeaponClass[] w) {
        double[][] score = new double[s.length][slots.size()];
        for (int m = 0; m < s.length; m++) for (int j = 0; j < slots.size(); j++) score[m][j] = Formation.fit(s[m], w[m], 0.5F, slots.get(j).kind());
        return Assign.best(score, new int[] {-1, -1}, 0.3);
    }

    @Test
    void placesAreHandedOutByFit() {
        List<Slot> slots = Formation.slots(Ground.OPEN, 2, Pace.NORMAL, WeaponClass.RIFLE, true);
        int[] got = handOut(slots, new Specialty[] {Specialty.MEDIC, Specialty.ASSAULT}, new WeaponClass[] {WeaponClass.SMG, WeaponClass.RIFLE});
        assertEquals(SlotKind.CLOSE, slots.get(got[0]).kind());
        assertEquals(SlotKind.FORWARD, slots.get(got[1]).kind());
        // Two alike in what they are good at: the guns decide.
        got = handOut(slots, new Specialty[] {Specialty.BREACHER, Specialty.BREACHER}, new WeaponClass[] {WeaponClass.MARKSMAN, WeaponClass.SHOTGUN});
        assertEquals(SlotKind.REAR_HIGH, slots.get(got[0]).kind());
        assertEquals(SlotKind.FORWARD, slots.get(got[1]).kind());
        // Two who want the same place: the better fit has it, the other her next best.
        got = handOut(slots, new Specialty[] {Specialty.MEDIC, Specialty.MEDIC}, new WeaponClass[] {WeaponClass.PISTOL, WeaponClass.MG});
        assertEquals(SlotKind.CLOSE, slots.get(got[0]).kind());
        assertTrue(slots.get(got[1]).kind() != SlotKind.CLOSE);
    }

    @Test
    void theRingFacesOutAllRound() {
        assertEquals(List.of(180F), Formation.ring(1));
        assertEquals(List.of(120F, -120F), Formation.ring(2));
        assertEquals(List.of(90F, 180F, -90F), Formation.ring(3));
        assertEquals(4, Formation.ring(4).size());
    }

    @Test
    void theFrameIsTheWayHeGoes() {
        Vec3 south = Formation.travel(0);
        assertEquals(0, south.x, 1e-6);
        assertEquals(1, south.z, 1e-6);
        assertEquals(0, Formation.yaw(south), 1e-4);
        assertEquals(90, Formation.yaw(new Vec3(-1, 0, 0)), 1e-4, "west is yaw 90");
        // Going south his right hand is west; a place 2 to the right and 3 behind.
        Vec3 at = Formation.at(Vec3.ZERO, south, new Slot(SlotKind.CLOSE, 2, 3, 0, false));
        assertEquals(-2, at.x, 1e-6);
        assertEquals(-3, at.z, 1e-6);
    }
}
