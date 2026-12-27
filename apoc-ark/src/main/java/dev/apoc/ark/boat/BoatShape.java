package dev.apoc.ark.boat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ObjIntConsumer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The boat, in its own space ({@link BoatPose}): what is drawn, what is solid and where its places are, all from here. Grey
 * boxes for now, to walk about on: the real boat will bring its own boxes and a look, and change nothing else.
 *
 * <p>12 long and 5 wide. The cabin's floor lies at the height of the deck, over the water. A foredeck, the cabin (4.6 by 4.4
 * inside) with a door opening aft and one forward, an afterdeck with a ladder at the stern. The gunwale is as high as a hit
 * throws a player, so they stay aboard; a jump clears it.
 */
public final class BoatShape {
    /** What a piece is for: how it is shaded, and whether it is solid. */
    enum Part {
        HULL(0x6E7276), DECK(0xA3A7AA), WALL(0xC4C7C9), ROOF(0x8C9195), FITTING(0x585C60), LADDER(0x585C60);

        final int colour;

        Part(int colour) {
            this.colour = colour;
        }
    }

    record Piece(Part part, AABB box) {}

    /** The deck, and the cabin's floor, over the water. */
    public static final double DECK = 0.5;
    static final double KEEL = -0.7, RAIL = DECK + 1.2, CEILING = DECK + 2.2, ROOF = CEILING + 0.15;
    private static final double SILL = DECK + 0.8, LINTEL = DECK + 1.75;
    private static final List<Piece> PIECES = new ArrayList<>();

    static {
        piece(Part.HULL, -2.5, KEEL, -6, 2.5, DECK - 0.06, 6);
        piece(Part.DECK, -2.5, DECK - 0.06, -6, 2.5, DECK, 6);
        // The gunwale: a bulwark, and a rail over it. Along both sides, round the bow, and at the stern on either side of the ladder.
        for (double side : new double[] {-2.5, 2.38}) {
            gunwale(side, -6, side + 0.12, -2.2);
            gunwale(side, 2.6, side + 0.12, 6);
        }
        gunwale(-2.38, 5.88, 2.38, 6);
        gunwale(-2.38, -6, -0.5, -5.88);
        gunwale(0.5, -6, 2.38, -5.88);
        // The cabin's sides, a window in each half; its aft wall with the door in the middle, its fore wall with the helm's window and the door to port.
        for (double side : new double[] {-2.5, 2.3}) {
            windows(side, -2.2, side + 0.2, 2.6, true, -1.8, 0, 0.4, 2.2);
        }
        windows(-2.3, -2.2, 2.3, -2.0, false, -2.0, -0.9, 0.9, 2.0);
        windows(-2.3, 2.4, 0.9, 2.6, false, -2.0, 0.5);
        piece(Part.WALL, 1.9, DECK, 2.4, 2.3, CEILING, 2.6);
        piece(Part.WALL, 0.9, DECK + 2, 2.4, 1.9, CEILING, 2.6);
        piece(Part.ROOF, -2.6, CEILING, -2.3, 2.6, ROOF, 2.7);
        // The helm, its seat, the bench along the port side.
        piece(Part.FITTING, -1.5, DECK, 1.95, -0.3, DECK + 0.85, 2.4);
        piece(Part.FITTING, -1.15, DECK, 0.95, -0.65, DECK + 0.45, 1.4);
        piece(Part.FITTING, 1.75, DECK, -1.8, 2.3, DECK + 0.45, 0.4);
        // The ladder: only to be seen, one climbs in LADDER.
        piece(Part.LADDER, -0.5, -1.3, -6.12, -0.42, RAIL, -6);
        piece(Part.LADDER, 0.42, -1.3, -6.12, 0.5, RAIL, -6);
        for (double y = -1.1; y < DECK; y += 0.35) piece(Part.LADDER, -0.42, y, -6.1, 0.42, y + 0.06, -6.02);
    }

    private static void piece(Part part, double x0, double y0, double z0, double x1, double y1, double z1) {
        PIECES.add(new Piece(part, new AABB(x0, y0, z0, x1, y1, z1)));
    }

    private static void gunwale(double x0, double z0, double x1, double z1) {
        piece(Part.WALL, x0, DECK, z0, x1, DECK + 0.75, z1);
        piece(Part.FITTING, x0, RAIL - 0.12, z0, x1, RAIL, z1);
        boolean along = z1 - z0 > x1 - x0;
        double from = along ? z0 : x0, to = along ? z1 : x1;
        int posts = Math.max(1, (int) Math.round((to - from) / 1.5));
        for (int i = 0; i <= posts; i++) {
            double at = from + (to - from - 0.1) * i / posts;
            if (along) piece(Part.FITTING, x0, DECK + 0.75, at, x1, RAIL - 0.12, at + 0.1);
            else piece(Part.FITTING, at, DECK + 0.75, z0, at + 0.1, RAIL - 0.12, z1);
        }
    }

    /** A wall with openings, given as from and to along it: windows, or, one that spans -0.9 to 0.9 being left between two, a door there. */
    private static void windows(double x0, double z0, double x1, double z1, boolean along, double... openings) {
        double from = along ? z0 : x0, to = along ? z1 : x1;
        boolean door = !along && to - from > 4;
        for (double[] part : door ? new double[][] {{from, -0.5}, {0.5, to}} : new double[][] {{from, to}}) {
            wall(x0, z0, x1, z1, along, part[0], part[1], DECK, SILL);
            wall(x0, z0, x1, z1, along, part[0], part[1], LINTEL, CEILING);
            double at = part[0];
            for (int i = 0; i < openings.length; i += 2) {
                if (openings[i] < part[0] || openings[i + 1] > part[1]) continue;
                wall(x0, z0, x1, z1, along, at, openings[i], SILL, LINTEL);
                at = openings[i + 1];
            }
            wall(x0, z0, x1, z1, along, at, part[1], SILL, LINTEL);
        }
        if (door) wall(x0, z0, x1, z1, false, -0.5, 0.5, DECK + 2, CEILING);
    }

    private static void wall(double x0, double z0, double x1, double z1, boolean along, double from, double to, double y0, double y1) {
        if (along) piece(Part.WALL, x0, y0, from, x1, y1, to);
        else piece(Part.WALL, from, y0, z0, to, y1, z1);
    }

    /** Gives {@code to} all that is drawn, each with its colour. */
    public static void draw(ObjIntConsumer<AABB> to) {
        for (Piece piece : PIECES) to.accept(piece.box(), piece.part().colour);
    }

    /** All that is solid to who is aboard. */
    static final List<AABB> SOLID = PIECES.stream().filter(p -> p.part() != Part.LADDER).map(Piece::box).toList();

    /** Its outline for the world about it: the hull with the gunwale, and the cabin over that. */
    static final List<AABB> OUTLINE = List.of(new AABB(-2.5, KEEL, -6, 2.5, RAIL, 6), new AABB(-2.6, RAIL, -2.3, 2.6, ROOF, 2.7));
    /** Under here no rain falls. */
    static final AABB ROOFED = new AABB(-2.6, DECK, -2.3, 2.6, CEILING, 2.7);
    /** Whoever touches this climbs. */
    static final AABB LADDER = new AABB(-0.6, -1.8, -6.7, 0.6, DECK + 0.35, -5.9);
    /** Whoever was aboard stays so while their feet are in here, in the air too. */
    static final AABB COLUMN = new AABB(-2.9, 0, -6.4, 2.9, 7, 6.4);

    /** A place to sit. */
    public enum Place {
        HELM(new Vec3(-0.9, DECK + 0.45, 1.17), new Vec3(-0.9, DECK, 0.5), 0),
        BENCH_FORE(new Vec3(1.98, DECK + 0.45, -0.1), new Vec3(1.2, DECK, -0.1), 90),
        BENCH_AFT(new Vec3(1.98, DECK + 0.45, -1.3), new Vec3(1.2, DECK, -1.3), 90);

        /** The top of the seat; where one stands who gets up. */
        final Vec3 seat, beside;
        /** Which way one faces there, in degrees clockwise from the bow. */
        final float turn;

        Place(Vec3 seat, Vec3 beside, float turn) {
            this.seat = seat;
            this.beside = beside;
            this.turn = turn;
        }
    }

    private BoatShape() {}

    /** Whether nothing solid of it is within {@code reach} of a place in its space. */
    static boolean far(Vec3 local, double reach) {
        return Math.abs(local.x) > 2.6 + reach || Math.abs(local.z) > 6 + reach || local.y > ROOF + reach || local.y < KEEL - reach;
    }
}
