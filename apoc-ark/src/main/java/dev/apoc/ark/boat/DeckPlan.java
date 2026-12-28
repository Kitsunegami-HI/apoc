package dev.apoc.ark.boat;

import dev.apoc.ark.boat.BoatShape.Fixture;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where on a boat one can stand, and how one walks from there to somewhere else aboard, in her own space: for a body so wide
 * and doors so open, each drawn up once from the boxes one runs into ({@link BoatShape}). The blocks of the world have no say.
 *
 * <p>The shortest way about boxes goes from corner to corner of them. So what is kept is where the middle of the body is as it
 * touches those, and how far it is from each to each; the rest is seen from where one stands.
 */
final class DeckPlan {
    /** Which part of her: the after deck, the cabin, the foredeck. From each to the next there is a door. */
    enum Room { AFT, CABIN, FORE }

    private record Rect(double x0, double z0, double x1, double z1) {
        boolean holds(double x, double z) {
            return x > x0 + E && x < x1 - E && z > z0 + E && z < z1 - E;
        }

        /** Whether the straight line from one place to another goes through it, not only along its edge. */
        boolean crossed(double ax, double az, double bx, double bz) {
            double from = 0, to = 1, dx = bx - ax, dz = bz - az;
            for (int i = 0; i < 2; i++) {
                double a = i == 0 ? ax : az, d = i == 0 ? dx : dz, low = (i == 0 ? x0 : z0) + E, high = (i == 0 ? x1 : z1) - E;
                if (Math.abs(d) < 1.0E-12) {
                    if (a <= low || a >= high) return false;
                    continue;
                }
                double s = (low - a) / d, t = (high - a) / d;
                from = Math.max(from, Math.min(s, t));
                to = Math.min(to, Math.max(s, t));
            }
            return from < to;
        }
    }

    /** A place in her space, on the deck. */
    private record Spot(double x, double z) {
        double to(Spot o) {
            return Math.hypot(o.x - x, o.z - z);
        }

        Vec3 at() {
            return new Vec3(x, BoatShape.DECK, z);
        }
    }

    /** The next place to walk to, and the shut door that is before it, if there is one. */
    record Leg(Vec3 next, @Nullable Fixture shut) {}

    /** How high whoever walks here is, in blocks: the doors let nobody through who is much higher. */
    static final double TALL = 1.95, TALLEST = 2;
    /** The widths there is a plan for: a zombie's, and that of what is broader. The doors are 1 wide. */
    private static final double[] WIDTHS = {0.6, 0.9};
    /** What is left between the body and what it goes by, in blocks: past the windlass to the bow a zombie has no more than that on either side. */
    static final double GAP = 0.008;
    /** So near the place before a shut door one is at that door. */
    private static final double AT = 0.35;
    private static final double E = 1.0E-6;

    private static final DeckPlan[] PLANS = new DeckPlan[WIDTHS.length * 4];

    static {
        for (int i = 0; i < PLANS.length; i++) PLANS[i] = new DeckPlan(WIDTHS[i / 4], (i & 1) != 0, (i & 2) != 0);
    }

    /** The plan for one so wide and high, by which doors are open; null if they are too big for her. */
    static @Nullable DeckPlan of(double width, double height, Predicate<Fixture> open) {
        if (height > TALLEST) return null;
        for (int i = 0; i < WIDTHS.length; i++) if (width <= WIDTHS[i] + 1.0E-3) return PLANS[i * 4 + (open.test(Fixture.DOOR_AFT) ? 1 : 0) + (open.test(Fixture.DOOR_FORE) ? 2 : 0)];
        return null;
    }

    /** From the body's middle to what it must not touch. */
    private final double reach;
    private final boolean aftOpen, foreOpen;
    private final List<Rect> solid = new ArrayList<>();
    private final Spot[] corners;
    /** How far it is on foot from each corner to each. */
    private final double[][] far;
    /** Where one stands touching two things at once, by room. */
    private final Map<Room, List<Spot>> meet = new EnumMap<>(Room.class);

    private DeckPlan(double width, boolean aftOpen, boolean foreOpen) {
        reach = width / 2 + GAP;
        this.aftOpen = aftOpen;
        this.foreOpen = foreOpen;
        for (AABB box : BoatShape.solid(aftOpen, foreOpen, true)) {
            if (box.maxY > BoatShape.DECK + E && box.minY < BoatShape.DECK + TALL) solid.add(new Rect(box.minX - reach, box.minZ - reach, box.maxX + reach, box.maxZ + reach));
        }
        List<Spot> all = new ArrayList<>();
        for (Rect r : solid) {
            for (Spot s : new Spot[] {new Spot(r.x0, r.z0), new Spot(r.x0, r.z1), new Spot(r.x1, r.z0), new Spot(r.x1, r.z1)}) if (stands(s) && !all.contains(s)) all.add(s);
        }
        // Before the windlass one who is broad has room, but no way there: they get no nearer than to the last corner.
        for (Room room : Room.values()) cutOff(room, all);
        corners = all.toArray(Spot[]::new);
        far = new double[corners.length][corners.length];
        for (int i = 0; i < corners.length; i++) for (int j = 0; j < corners.length; j++) far[i][j] = clear(corners[i], corners[j]) ? corners[i].to(corners[j]) : Double.POSITIVE_INFINITY;
        for (int k = 0; k < corners.length; k++) for (int i = 0; i < corners.length; i++) for (int j = 0; j < corners.length; j++) far[i][j] = Math.min(far[i][j], far[i][k] + far[k][j]);
        for (Room room : Room.values()) meet.put(room, new ArrayList<>());
        for (double x : solid.stream().flatMap(r -> Stream.of(r.x0, r.x1)).distinct().toList()) {
            for (double z : solid.stream().flatMap(r -> Stream.of(r.z0, r.z1)).distinct().toList()) {
                Spot s = new Spot(x, z);
                if (stands(s) && reached(s)) meet.get(room(s.at())).add(s);
            }
        }
    }

    /** Takes from {@code all} the corners of {@code room} one does not get to from its door. */
    private void cutOff(Room room, List<Spot> all) {
        List<Spot> found = new ArrayList<>(List.of(before(room == Room.FORE ? Fixture.DOOR_FORE : Fixture.DOOR_AFT, room == Room.AFT)));
        for (int i = 0; i < found.size(); i++) {
            Spot from = found.get(i);
            for (Spot s : all) if (room(s.at()) == room && !found.contains(s) && clear(from, s)) found.add(s);
        }
        all.removeIf(s -> room(s.at()) == room && !found.contains(s));
    }

    /** Whether one gets to {@code s}, where one can stand: to its own corner of the deck, or to none. */
    private boolean reached(Spot s) {
        for (Spot corner : corners) if (clear(corner, s)) return true;
        return false;
    }

    private boolean stands(Spot s) {
        if (s.z < BoatShape.STERN + reach - E || BoatShape.beyond(s.x, s.z, reach) > E) return false;
        for (Rect r : solid) if (r.holds(s.x, s.z)) return false;
        return true;
    }

    /** Whether one gets from {@code a} to {@code b}, at both of which one can stand, straight: the bulwark bends inwards nowhere. */
    private boolean clear(Spot a, Spot b) {
        for (Rect r : solid) if (r.crossed(a.x, a.z, b.x, b.z)) return false;
        return true;
    }

    /** Whether one can stand at {@code at}, with nothing nearer than {@link #GAP}, and get there. */
    boolean stands(Vec3 at) {
        Spot s = new Spot(at.x, at.z);
        return stands(s) && reached(s);
    }

    // ---- The rooms, and the doors between them.

    /** Which part of her {@code at} is in, or beside; null if it is on the roof. */
    static @Nullable Room room(Vec3 at) {
        AABB roof = BoatShape.ROOFED;
        if (at.y > roof.maxY - 0.1 && at.x > roof.minX - 0.3 && at.x < roof.maxX + 0.3 && at.z > roof.minZ - 0.3 && at.z < roof.maxZ + 0.3) return null;
        double aft = Fixture.DOOR_AFT.box.getCenter().z, fore = Fixture.DOOR_FORE.box.getCenter().z;
        if (at.z < aft) return Room.AFT;
        if (at.z > fore) return Room.FORE;
        // On the rail along its outside one is at the deck that is nearer.
        return Math.abs(at.x) < BoatShape.SIDE ? Room.CABIN : at.z < (aft + fore) / 2 ? Room.AFT : Room.FORE;
    }

    /** Before that door, on this side of it or the other: the body's length off its leaf. */
    private Spot before(Fixture door, boolean aft) {
        return new Spot(door == Fixture.DOOR_AFT ? 0 : 1.4, aft ? door.box.minZ - reach : door.box.maxZ + reach);
    }

    /** The first shut door on the way from one room to another; null if there is none. */
    private @Nullable Fixture shut(Room from, Room to) {
        boolean first = !aftOpen && from != to && (from == Room.AFT || to == Room.AFT), second = !foreOpen && from != to && (from == Room.FORE || to == Room.FORE);
        return first && !(second && from == Room.FORE) ? Fixture.DOOR_AFT : second ? Fixture.DOOR_FORE : null;
    }

    // ---- What is asked of it, by the server alone.

    /** Where somebody was last on the way to, and the place that is; and one that was last looked for, and how far it is to there from each corner that sees it. */
    private @Nullable Vec3 sought;
    private @Nullable Spot goal, seen;
    private double[] left;

    /** The way from {@code from} to {@code to}, or as near to that as one can stand in the room it is in: the next of it. Null if one of them is on the roof. */
    @Nullable Leg leg(Vec3 from, Vec3 to) {
        Room here = room(from), there = room(to);
        if (here == null || there == null) return null;
        Spot at = standing(from, here);
        Fixture door = shut(here, there);
        if (door == null) {
            // Those who are after the same one ask for the same place.
            if (!to.equals(sought)) goal = standing(to, there);
            sought = to;
            return new Leg(next(at, goal).at(), null);
        }
        boolean aft = here.ordinal() < (door == Fixture.DOOR_AFT ? Room.CABIN : Room.FORE).ordinal();
        Spot before = before(door, aft);
        return at.to(before) < AT ? new Leg(before(door, !aft).at(), door) : new Leg(next(at, before).at(), null);
    }

    private Spot next(Spot from, Spot to) {
        // As near to a corner as makes no difference one sees past it.
        List<Spot> eyes = new ArrayList<>(List.of(from));
        for (Spot corner : corners) if (corner.to(from) <= GAP) eyes.add(corner);
        if (!to.equals(seen)) {
            seen = to;
            left = new double[corners.length];
            for (int j = 0; j < left.length; j++) left[j] = clear(corners[j], to) ? corners[j].to(to) : Double.POSITIVE_INFINITY;
        }
        double least = Double.POSITIVE_INFINITY;
        Spot best = to;
        for (Spot eye : eyes) {
            if (clear(eye, to)) return to;
            for (int i = 0; i < corners.length; i++) {
                double by = eye.to(corners[i]);
                if (by >= least || corners[i].to(from) <= GAP || !clear(eye, corners[i])) continue;
                for (int j = 0; j < corners.length; j++) {
                    double all = by + far[i][j] + left[j];
                    if (all >= least) continue;
                    least = all;
                    best = corners[i];
                }
            }
        }
        return best;
    }

    /** The place in {@code room} nearest to {@code at} where one can stand; that itself, if one can. */
    Vec3 nearest(Vec3 at, Room room) {
        return standing(at, room).at();
    }

    private Spot standing(Vec3 at, Room room) {
        Spot s = new Spot(at.x, at.z);
        // From the roof there may be room in the cabin under them.
        if (room(s.at()) == room) {
            if (stands(s) && reached(s)) return s;
            // Touching something: a hair off it.
            Spot near = out(s);
            if (near.to(s) < 4 * GAP && stands(near) && reached(near)) return near;
        }
        // Else inside the room first, and out of what is there.
        double z0 = room == Room.AFT ? BoatShape.STERN : room == Room.CABIN ? BoatShape.AFT_IN : BoatShape.FORE, z1 = room == Room.AFT ? BoatShape.AFT : room == Room.CABIN ? BoatShape.FORE_IN : BoatShape.BOW;
        double wide = room == Room.CABIN ? BoatShape.SIDE_IN : BoatShape.BEAM;
        Vec3 in = at;
        for (int i = 0; i < 6; i++) in = BoatShape.inside(Mth.clamp(in.x, reach - wide, wide - reach), Mth.clamp(in.z, z0 + reach, z1 - reach), reach);
        Spot from = new Spot(in.x, in.z), best = from;
        if (stands(from) && room(from.at()) == room && reached(from)) return from;
        // Beside what is there: where two things meet, or on the edge of one.
        double least = Double.POSITIVE_INFINITY;
        for (Spot both : meet.get(room)) {
            if (both.to(s) >= least) continue;
            least = both.to(s);
            best = both;
        }
        for (Rect r : solid) {
            for (Spot edge : new Spot[] {new Spot(r.x0, from.z), new Spot(r.x1, from.z), abreast(from.x, r.z0), abreast(from.x, r.z1)}) {
                if (edge.to(s) >= least || !stands(edge) || room(edge.at()) != room || !reached(edge)) continue;
                least = edge.to(s);
                best = edge;
            }
        }
        return best;
    }

    /** At {@code x}, or as far out as the bulwark lets one be there. */
    private Spot abreast(double x, double z) {
        double wide = Math.max(0, BoatShape.wide(z, reach));
        return new Spot(Mth.clamp(x, -wide, wide), z);
    }

    /** Out of whatever {@code s} is in, each time the shortest way. */
    private Spot out(Spot s) {
        for (int i = 0; i < 8 && !stands(s); i++) {
            Vec3 in = BoatShape.inside(s.x, s.z, reach);
            s = new Spot(in.x, Math.max(in.z, BoatShape.STERN + reach));
            for (Rect r : solid) {
                if (!r.holds(s.x, s.z)) continue;
                double[] by = {r.x0 - s.x, r.x1 - s.x, r.z0 - s.z, r.z1 - s.z};
                int least = 0;
                for (int k = 1; k < 4; k++) if (Math.abs(by[k]) < Math.abs(by[least])) least = k;
                s = new Spot(s.x + (least < 2 ? by[least] : 0), s.z + (least < 2 ? 0 : by[least]));
            }
        }
        return s;
    }
}
