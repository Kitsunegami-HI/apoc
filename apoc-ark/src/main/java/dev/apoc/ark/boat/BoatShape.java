package dev.apoc.ark.boat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The boat, in its own space ({@link BoatPose}): what is solid, and where its places and what one uses on it are. How it looks
 * is drawn by {@code tools/art} ({@code cabin_boat.py}), in the same space and sixteenths of a block; the numbers here are its.
 *
 * <p>12 long and 5 wide. The cabin's floor lies at the height of the deck, over the water. A foredeck that tapers to the bow,
 * the cabin with a door aft and one forward, an afterdeck with a ladder at the stern. The gunwale is as high as a hit throws
 * a player, so they stay aboard; a jump clears it.
 */
public final class BoatShape {
    /** The deck, and the cabin's floor, over the water. */
    public static final double DECK = 0.5;
    static final double KEEL = -0.7, RAIL = DECK + 1.2;
    /** From her middle to the tyre at her bow, and to the strake along her sides. */
    public static final double BOW = 6.5, BEAM = 2.62;
    static final double ROOF = px(46.8);
    static final double STERN = -6;
    private static final double CEILING = px(43), EAVES = px(45.4), MAST = px(81.5);
    /** The cabin's walls: out and in. */
    static final double SIDE = px(38), SIDE_IN = px(36), AFT = px(-35), AFT_IN = px(-33.5), FORE = px(41), FORE_IN = px(39.5);
    /** Through the walls, for shots alone. A sheet covers the aftermost pane to starboard. */
    private static final List<AABB> WINDOWS = List.of(
            new AABB(SIDE_IN, px(22), px(-31), SIDE, px(37), px(-11.5)),
            new AABB(SIDE_IN, px(22), px(-8), SIDE, px(37), px(11.5)),
            new AABB(-SIDE, px(22), px(-8), -SIDE_IN, px(37), px(11.5)),
            new AABB(SIDE_IN, px(22), px(15), SIDE, px(37), px(36)),
            new AABB(-SIDE, px(22), px(15), -SIDE_IN, px(37), px(36)),
            new AABB(px(-34.5), px(22.5), FORE_IN, px(-2.5), px(37.5), px(45)),
            new AABB(px(0.5), px(22.5), FORE_IN, px(10.5), px(37.5), px(45)),
            new AABB(px(14.5), px(22), AFT, px(31.5), px(36.5), AFT_IN));
    /** The rail beside the cabin, lower than the gunwale. */
    private static final double SIDE_RAIL = 1.306;

    /** Along her: how far the bulwark is from her middle within, at the deck, and without. */
    private static final double[][] WITHIN = {{-6, 2.238}, {-4.868, 2.335}, {-2.499, 2.358}, {0.997, 2.358}, {2.732, 2.277}, {3.827, 2.034}, {4.73, 1.551}, {5.419, 0.877}, {5.756, 0.287}, {5.856, 0}, {7, 0}};
    private static final double[][] WITHOUT = {{-6, 2.375}, {-4.875, 2.475}, {-2.5, 2.5}, {1, 2.5}, {2.75, 2.475}, {3.875, 2.325}, {4.812, 1.975}, {5.562, 1.4}, {6.062, 0.713}, {6.287, 0.1}};
    /** How long a step of the tapered bow is. */
    private static final double STEP = 0.125;

    /** An upright plane: whatever is before it, by {@code x * nx + z * nz <= d}, is within. */
    record Side(double nx, double nz, double d) {}

    /** The bulwark from within, as it is drawn: it runs in to the bow at a slant, and one slides along it. */
    private static final List<Side> BULWARK = new ArrayList<>();
    /** All that is solid whichever door is open; and the slanting bow for whoever comes to it from without or from above, in steps. */
    private static final List<AABB> FAST = new ArrayList<>(), STEPS = new ArrayList<>();
    /** Of that what the deck is the top of. */
    static final List<AABB> HULL;

    static {
        for (int i = 0; i + 1 < WITHIN.length - 1; i++) {
            double dz = WITHIN[i + 1][0] - WITHIN[i][0], dx = WITHIN[i + 1][1] - WITHIN[i][1], l = Math.hypot(dx, dz);
            for (int side : new int[] {-1, 1}) BULWARK.add(new Side(side * dz / l, -dx / l, (WITHIN[i][1] * dz - WITHIN[i][0] * dx) / l));
        }
        // The hull with the deck on it, and the bulwark: straight as far as the cabin's front, from there in steps.
        solid(-2.5, KEEL, STERN, 2.5, DECK, FORE);
        both(2.34, DECK, STERN, 2.5, RAIL, AFT);
        both(SIDE, DECK, AFT, 2.53, SIDE_RAIL, FORE);
        both(0.5, DECK, STERN, 2.5, RAIL, px(-94));
        for (double z = FORE; z < WITHOUT[WITHOUT.length - 1][0]; z += STEP) {
            double out = along(WITHOUT, z + STEP / 2), in = along(WITHIN, z);
            solid(-out, KEEL, z, out, DECK, z + STEP);
            STEPS.add(new AABB(in, DECK, z, out, RAIL, z + STEP));
            STEPS.add(new AABB(-out, DECK, z, -in, RAIL, z + STEP));
        }
        HULL = FAST.stream().filter(box -> box.maxY == DECK).toList();
        // The cabin: its sides, windows and all; its aft wall and its front, which leans out over the deck, with the doors in them; the roof.
        both(SIDE_IN, DECK, AFT, SIDE, CEILING, FORE);
        both(0.5, DECK, AFT, SIDE, CEILING, AFT_IN);
        solid(-0.5, px(40), AFT, 0.5, CEILING, AFT_IN);
        solid(-SIDE, DECK, FORE_IN, px(14.4), px(21.6), FORE);
        solid(-SIDE, px(21.6), FORE_IN, px(12.8), CEILING, px(45));
        solid(px(12.8), px(21.6), FORE_IN, px(14.4), CEILING, FORE);
        solid(px(14.4), px(40), FORE_IN, px(30.4), CEILING, FORE);
        solid(px(30.4), DECK, FORE_IN, SIDE, CEILING, FORE);
        solid(px(-41), CEILING, px(-38.6), px(41), EAVES, px(48.6));
        solid(px(-37), EAVES, px(-35.6), px(37), ROOF, px(45.6));
        // On it: the mast, the searchlight, the solar panel, a crate.
        solid(px(-1.3), ROOF, px(-15.3), px(1.3), MAST, px(-12.7));
        solid(px(-23.6), ROOF, px(35.6), px(-16.4), px(56.8), px(41));
        solid(px(13), ROOF, px(-30), px(35), px(51.5), px(4));
        solid(px(-34), ROOF, px(-22), px(-15), px(54.4), px(-6));
        // In it: the helm, its chair, the bench along the port side, the lockers, the heater.
        solid(-1.64, DECK, px(30.9), px(-2.8), px(21.7), FORE_IN);
        solid(-1.175, DECK, 0.93, -0.625, px(15.2), 1.43);
        solid(-1.16, px(15.2), 0.81, -0.64, px(25.4), 0.95);
        solid(px(27.5), DECK, AFT_IN, SIDE_IN, px(15.2), px(22.4));
        solid(-SIDE_IN, DECK, AFT_IN, px(-10.2), px(36), px(-24.6));
        solid(-SIDE_IN, DECK, px(-8.6), px(-29.8), px(19.4), px(6));
        // On deck: the air pump, a box of leeks; the windlass, the samson post.
        solid(1.28, DECK, -4.8, 2.34, 2.3, -3.4);
        solid(px(-36.4), DECK, px(-56), px(-26.6), px(13.2), px(-39));
        solid(px(-10.2), DECK, px(63.4), px(10.2), 1, px(70.6));
        solid(px(-1.7), DECK, px(87), px(1.7), px(17), px(90.4));
    }

    private static double px(double sixteenths) {
        return sixteenths / 16;
    }

    private static void solid(double x0, double y0, double z0, double x1, double y1, double z1) {
        FAST.add(new AABB(x0, y0, z0, x1, y1, z1));
    }

    /** To port, and the same to starboard. */
    private static void both(double x0, double y0, double z0, double x1, double y1, double z1) {
        solid(x0, y0, z0, x1, y1, z1);
        solid(-x1, y0, z0, -x0, y1, z1);
    }

    private static double along(double[][] line, double z) {
        for (int i = 0; i + 1 < line.length; i++) if (z <= line[i + 1][0]) return Mth.clampedMap(z, line[i][0], line[i + 1][0], line[i][1], line[i + 1][1]);
        return line[line.length - 1][1];
    }

    /** What one uses on her by hand: the first few are on or off, and a door that is on is open. */
    public enum Fixture {
        /** Slides to starboard, outside. */
        DOOR_AFT(new AABB(px(-8.5), DECK, px(-36.1), px(8.5), px(41), px(-35.3))),
        /** Swings in, to port. */
        DOOR_FORE(new AABB(px(14.4), DECK, px(39.6), px(30.5), px(40), px(40.5))),
        /** The levers beside the wheel. */
        ENGINE(new AABB(px(-8.2), px(21), px(33), px(-3), px(29), px(38.6))),
        /** The board before the wheel: to port, and to starboard. */
        LAMP(new AABB(px(-9.6), px(18.4), px(30.3), px(-2.8), px(22), px(33))), LIGHTS(new AABB(px(-26.4), px(18.4), px(30.3), px(-19.2), px(22.4), px(34.8))),
        LOCKER_LIFESAVING(new AABB(px(-35.7), DECK, AFT_IN, px(-22.9), px(36.1), px(-24.5))), LOCKER_TOOLS(new AABB(px(-22.9), DECK, AFT_IN, px(-10.1), px(36.1), px(-24.5))),
        HATCH(new AABB(px(-9.5), px(7.4), px(-60.5), px(9.5), px(8.3), px(-41.5)));

        private static final double FRAME = px(3);
        /** Where it is, a door while it is shut. */
        final AABB box;

        Fixture(AABB box) {
            this.box = box;
        }

        /** Its name in the language files, and where it is saved. */
        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean isDoor() {
            return this == DOOR_AFT || this == DOOR_FORE;
        }

        boolean isLocker() {
            return this == LOCKER_LIFESAVING || this == LOCKER_TOOLS;
        }

        /** A place to take hold of it by. */
        public Vec3 handle(boolean on) {
            return handles(on).getFirst().getCenter();
        }

        /** Where one takes hold of it. A door that is open: of its leaf, where that is by then, or of the frame, from either side. */
        List<AABB> handles(boolean on) {
            if (!on || !isDoor()) return List.of(box.inflate(0.01));
            boolean aft = this == DOOR_AFT;
            double x0 = aft ? -0.5 : px(14.4), x1 = aft ? 0.5 : px(30.4), z0 = (aft ? AFT : FORE_IN) - 0.03, z1 = (aft ? AFT_IN : FORE) + 0.03;
            return List.of(aft ? box.move(px(-16.6), 0, 0).inflate(0.02) : new AABB(px(29.2), DECK, px(23.4), px(30.6), px(40), FORE_IN),
                    new AABB(x0 - FRAME, DECK, z0, x0, px(40) + FRAME, z1), new AABB(x1, DECK, z0, x1 + FRAME, px(40) + FRAME, z1), new AABB(x0, px(40), z0, x1, px(40) + FRAME, z1));
        }
    }

    /** All that is solid to who is aboard, by which doors are open; and all that to who is within the bulwark, which {@link #along} keeps them in. */
    private static final List<List<AABB>> SOLID = List.of(shut(true, true, STEPS), shut(false, true, STEPS), shut(true, false, STEPS), shut(false, false, STEPS)),
            WITHIN_IT = List.of(shut(true, true, List.of()), shut(false, true, List.of()), shut(true, false, List.of()), shut(false, false, List.of()));

    private static List<AABB> shut(boolean aft, boolean fore, List<AABB> steps) {
        List<AABB> all = new ArrayList<>(FAST);
        all.addAll(steps);
        if (aft) all.add(Fixture.DOOR_AFT.box);
        if (fore) all.add(Fixture.DOOR_FORE.box);
        return List.copyOf(all);
    }

    static List<AABB> solid(boolean aftOpen, boolean foreOpen, boolean within) {
        return (within ? WITHIN_IT : SOLID).get((aftOpen ? 1 : 0) + (foreOpen ? 2 : 0));
    }

    /** Both faces of a wall count, including the outer one where a box ends. */
    static boolean window(Vec3 at) {
        for (AABB pane : WINDOWS) if (pane.distanceToSqr(at) < 1e-12) return true;
        return false;
    }

    /** Its outline for the world about it: the hull with the gunwale, narrower to the bow, and the cabin over that. */
    static final List<AABB> OUTLINE = List.of(new AABB(-BEAM, KEEL, STERN, BEAM, RAIL, 4.2), new AABB(-2.3, KEEL, 4.2, 2.3, RAIL, 5.1), new AABB(-1.87, KEEL, 5.1, 1.87, RAIL, 5.8),
            new AABB(-1.2, KEEL, 5.8, 1.2, RAIL, BOW), new AABB(px(-41), RAIL, px(-38.6), px(41), ROOF, px(48.6)));
    /** Under here no rain falls. */
    static final AABB ROOFED = new AABB(px(-41), DECK, px(-38.6), px(41), CEILING, px(48.6));
    /** The cabin, from wall to wall: whoever's feet are in here is in it; theirs who sit there are a little under its floor. */
    static final AABB CABIN = new AABB(-SIDE_IN, DECK - 0.3, AFT_IN, SIDE_IN, CEILING, FORE_IN);
    /** Whoever touches this climbs. */
    static final AABB LADDER = new AABB(-0.6, -1.8, -6.7, 0.6, DECK + 0.35, -5.9);
    /** Whoever was aboard stays so while their feet are in here, in the air too. */
    static final AABB COLUMN = new AABB(-2.9, 0, -6.4, 2.9, 7, 6.6);

    /** A place to sit: at the helm, and four along the bench, from aft. */
    public enum Place {
        HELM(new Vec3(-0.9, DECK + 0.45, 1.17), new Vec3(-0.9, DECK, 0.5), 0), BENCH_1(px(-20.6)), BENCH_2(px(-7.8)), BENCH_3(px(5)), BENCH_4(px(17.8));

        /** The top of the seat; where one stands who gets up. */
        final Vec3 seat, beside;
        /** Which way one faces there, in degrees clockwise from the bow. */
        final float turn;

        Place(Vec3 seat, Vec3 beside, float turn) {
            this.seat = seat;
            this.beside = beside;
            this.turn = turn;
        }

        Place(double z) {
            this(new Vec3(1.98, DECK + 0.45, z), new Vec3(1.2, DECK, z), 90);
        }

        boolean onBench() {
            return this != HELM;
        }
    }

    /** Where one lies on the bench: along either half of it, over two of its places. */
    static Vec3 lying(boolean aft) {
        return new Vec3(1.95, px(15.2), aft ? -0.95 : 0.5);
    }

    private BoatShape() {}

    /** How far it is from her outline to {@code local}, squared: nothing if that is in it. */
    static double off(Vec3 local) {
        double least = Double.MAX_VALUE;
        for (AABB box : OUTLINE) least = Math.min(least, box.distanceToSqr(local));
        return least;
    }

    /** Whether nothing solid of it is within {@code reach} of a place in its space. */
    static boolean far(Vec3 local, double reach) {
        return Math.abs(local.x) > BEAM + reach || Math.abs(local.z) > BOW + reach || local.y > MAST + reach || local.y < KEEL - reach;
    }

    /** How far past the bulwark's inside somebody may be, in blocks, and still be within it: they are kept from going any further. */
    private static final double PAST = 0.2;

    /** Whether {@code box}, going by {@code v}, is on her deck within the bulwark, and not above it. */
    static boolean within(AABB box, Vec3 v) {
        if (box.minY + v.y >= RAIL || box.minY < DECK - 0.1) return false;
        double half = box.getXsize() / 2, x = (box.minX + box.maxX) / 2, z = (box.minZ + box.maxZ) / 2;
        for (Side side : BULWARK) if (x * side.nx + z * side.nz + half * (Math.abs(side.nx) + Math.abs(side.nz)) > side.d + PAST) return false;
        return true;
    }

    /**
     * {@code v} as far as the bulwark lets {@code box} go that is {@link #within} it, and along that for the rest: it slants in to
     * the bow, where steps would stop whoever walks along it. {@code v} itself if it is not in their way.
     */
    static Vec3 along(AABB box, Vec3 v) {
        double half = box.getXsize() / 2, x0 = (box.minX + box.maxX) / 2, z0 = (box.minZ + box.maxZ) / 2, x = x0 + v.x, z = z0 + v.z;
        for (int i = 0; i < 4; i++) {
            Side worst = null;
            double most = 1.0E-7;
            for (Side side : BULWARK) {
                double reach = half * (Math.abs(side.nx) + Math.abs(side.nz)) - side.d, was = x0 * side.nx + z0 * side.nz + reach;
                double off = x * side.nx + z * side.nz + reach - Math.max(0, was);
                if (off <= most) continue;
                most = off;
                worst = side;
            }
            if (worst == null) return i == 0 ? v : new Vec3(x - x0, v.y, z - z0);
            x -= worst.nx * most;
            z -= worst.nz * most;
        }
        return new Vec3(0, v.y, 0);
    }

    /** How far past the bulwark's inside a body is that reaches {@code half} from its middle at {@code x}, {@code z}: nothing or less if it is within. */
    static double beyond(double x, double z, double half) {
        return beyond(side(x, z, half), x, z, half);
    }

    private static double beyond(Side side, double x, double z, double half) {
        return x * side.nx + z * side.nz + half * (Math.abs(side.nx) + Math.abs(side.nz)) - side.d;
    }

    /** The side of the bulwark it is furthest beyond, or nearest to. */
    private static Side side(double x, double z, double half) {
        Side most = BULWARK.getFirst();
        for (Side side : BULWARK) if (beyond(side, x, z, half) > beyond(most, x, z, half)) most = side;
        return most;
    }

    /** How far to either side of her middle a body has room within the bulwark, so far along her. */
    static double wide(double z, double half) {
        double least = Double.POSITIVE_INFINITY;
        for (Side side : BULWARK) if (side.nx > 0) least = Math.min(least, (side.d - z * side.nz - half * (side.nx + Math.abs(side.nz))) / side.nx);
        return least;
    }

    /** Where within the bulwark it is, brought in from {@code x}, {@code z}. */
    static Vec3 inside(double x, double z, double half) {
        for (int i = 0; i < 12; i++) {
            Side side = side(x, z, half);
            double off = beyond(side, x, z, half);
            if (off <= 0) break;
            x -= side.nx * off;
            z -= side.nz * off;
        }
        return new Vec3(x, DECK, z);
    }

    // ---- Holding on to her from the water.

    /** How far off her side whoever hangs there is, half as wide as that, and their feet under what their hands have hold of. */
    private static final double OFF = 0.15, HALF = 0.3, HANGS = 2.2;
    /** Across the stern: from the one to the other the ladder is in the way. */
    private static final double BESIDE_LADDER = 0.95;
    /** Where they hang: a line round her, as pairs of ends. */
    private static final List<Vec3> SIDES = new ArrayList<>();

    static {
        for (int i = 0; i + 1 < WITHOUT.length; i++) hangs(WITHOUT[i][1], WITHOUT[i][0], WITHOUT[i + 1][1], WITHOUT[i + 1][0]);
        double[] bow = WITHOUT[WITHOUT.length - 1];
        hangs(bow[1], bow[0], 0, bow[0]);
        SIDES.add(new Vec3(WITHOUT[0][1], 0, STERN - HALF - OFF));
        SIDES.add(new Vec3(BESIDE_LADDER, 0, STERN - HALF - OFF));
    }

    private static void hangs(double x0, double z0, double x1, double z1) {
        double l = Math.hypot(x1 - x0, z1 - z0), nx = (z1 - z0) / l, nz = (x0 - x1) / l, off = HALF * (Math.abs(nx) + Math.abs(nz)) + OFF;
        SIDES.add(new Vec3(x0 + nx * off, 0, z0 + nz * off));
        SIDES.add(new Vec3(x1 + nx * off, 0, z1 + nz * off));
    }

    /** Where on that line somebody hangs, nearest to {@code from}: their feet. */
    static Vec3 side(Vec3 from) {
        double x = Math.abs(from.x), least = Double.MAX_VALUE, atX = 0, atZ = 0;
        for (int i = 0; i < SIDES.size(); i += 2) {
            Vec3 a = SIDES.get(i), b = SIDES.get(i + 1);
            double dx = b.x - a.x, dz = b.z - a.z, t = Mth.clamp(((x - a.x) * dx + (from.z - a.z) * dz) / (dx * dx + dz * dz), 0, 1);
            double px = a.x + t * dx, pz = a.z + t * dz, off = (x - px) * (x - px) + (from.z - pz) * (from.z - pz);
            if (off >= least) continue;
            least = off;
            atX = px;
            atZ = pz;
        }
        // Down to the lower rail beside the cabin, and up again.
        double top = Mth.lerp(Mth.clamp(Math.min(atZ - (AFT - 0.5), FORE + 0.5 - atZ) / 0.5, 0, 1), RAIL, SIDE_RAIL);
        return new Vec3(from.x < 0 ? -atX : atX, top - HANGS, atZ);
    }

    /** {@code v}, which {@link #along} has, as far as {@code box} gets with it {@link #within} the bulwark, {@code solid} being in its way: what that takes from it must not leave it beyond the bulwark. */
    static Vec3 slide(List<AABB> solid, AABB box, Vec3 v, double step, boolean onGround) {
        Vec3 got = Boxes.slide(solid, box, v, step, onGround);
        for (int i = 0; i < 3; i++) {
            Vec3 in = along(box, got);
            if (in == got) return got;
            got = Boxes.slide(solid, box, in, step, onGround);
        }
        return new Vec3(0, got.y, 0);
    }

    /** What somebody looking from {@code from} as far as {@code to} takes hold of, and where; null if it is nothing, or something solid is before it. */
    public static @Nullable Aim aim(Vec3 from, Vec3 to, Predicate<Fixture> on) {
        double solid = nearest(solid(on.test(Fixture.DOOR_AFT), on.test(Fixture.DOOR_FORE), false), from, to);
        Aim best = null;
        for (Fixture fixture : Fixture.values()) {
            for (AABB box : fixture.handles(on.test(fixture))) {
                Vec3 at = box.clip(from, to).orElse(null);
                if (at == null || at.distanceTo(from) > solid + 0.03 || best != null && at.distanceTo(from) >= best.at().distanceTo(from)) continue;
                best = new Aim(fixture, at);
            }
        }
        return best;
    }

    /** A fixture, and where on her somebody aims at it. */
    public record Aim(Fixture fixture, Vec3 at) {}

    /** The fixture that is at {@code at}; null if there is none. */
    public static @Nullable Aim at(Vec3 at, Predicate<Fixture> on) {
        for (Fixture fixture : Fixture.values()) for (AABB box : fixture.handles(on.test(fixture))) if (box.inflate(0.01).contains(at)) return new Aim(fixture, at);
        return null;
    }

    /** How far it is from {@code from} towards {@code to} to the first of {@code boxes}. */
    static double nearest(List<AABB> boxes, Vec3 from, Vec3 to) {
        double least = Double.MAX_VALUE;
        for (AABB box : boxes) {
            Vec3 at = box.clip(from, to).orElse(null);
            if (at != null) least = Math.min(least, at.distanceTo(from));
        }
        return least;
    }
}
