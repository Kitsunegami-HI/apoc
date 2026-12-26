package dev.apoc.land.place;

import dev.apoc.land.look.Patches;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.phys.Vec3;

/**
 * The ways that bring one to a place ({@link Place.Lead}) and those between its buildings ({@link Place.Track}): where they
 * run, by the ground and the seed alone, before anything is built. A lead goes straight out of the door and then with the
 * slope, four blocks at a time, where it climbs or falls least. One with stairs climbs only where it runs along the blocks, with
 * a block before each step and one behind it: so a stair is a straight row across it. What they are of {@link Way} says; {@link TrackPiece} builds them.
 */
public final class Track {
    /** A lead shorter than this says nothing: it is left out. */
    private static final int LEAST = 16;
    /** It is walked in stretches of so many blocks, and built in pieces of so many. */
    static final int STRETCH = 4, PIECE = 8;
    /** So far beside it the land is made to meet it, the first block level and then one up or down for each block out; and so far it is itself cut into the land or laid over it, at most: one more right before the door, where the land falls away. */
    public static final int SHOULDER = 3;
    private static final int DIG = 2;
    /** So far before water it ends; and so far off its end a path of the land is seen. */
    private static final int SHORE = 8, IN_SIGHT = 96;
    /** Directions: a sixteenth of a turn from one to the next, from the east on by the south. */
    private static final int WAYS = 16;
    private static final double SIXTEENTH = Math.PI / 8;
    /** So near the middle of a path of the land's one is on it. */
    private static final float ON_PATH = 1.5f;

    private Track() {}

    /** What a walk asks of the world besides its heights. */
    interface Land {
        /** Null if there is none. */
        Way way(ResourceLocation id);

        /** How far it is to the nearest path of the land's own, about; NaN where the land has none. */
        float path(int x, int z);

        /** Whether the land there is one of ours: else the game's grass and dirt lie there. */
        boolean ours(int x, int z);
    }

    /** Something that stands beside a way: in which column, so far along it, the {@code n}th of its kind, its front that way. */
    record Stop(int x, int z, int along, Way.Beside what, int n, Direction faces) {}

    /**
     * One as it was walked.
     *
     * @param points its middle, a block from one to the next, from the door on; each as high as the highest block of its ground. None if there was no room for it
     * @param boxes  what it takes, in short lengths
     */
    public record Walked(Way way, List<Vec3> points, List<Stop> stops, List<BoundingBox> boxes) {
        public int length() {
            return Math.max(0, points.size() - 1);
        }

        /** Its ground every few blocks, and at its end. */
        public List<BlockPos> line() {
            return IntStream.range(0, points.size()).filter(i -> i % STRETCH == 0 || i == points.size() - 1).mapToObj(i -> BlockPos.containing(points.get(i))).toList();
        }

        /** Where on it the middle of a column lies: how far along, and how far aside; null if that is further than {@code by}. */
        private double[] spot(int x, int z, double by) {
            double px = x + 0.5, pz = z + 0.5, along = 0, least = by * by;
            boolean any = false;
            // The boxes go as far as its shoulders; who asks for more looks so much further.
            int more = Math.max(0, Mth.ceil(by - way.half() - SHOULDER));
            if (boxes.stream().noneMatch(b -> x >= b.minX() - more && x <= b.maxX() + more && z >= b.minZ() - more && z <= b.maxZ() + more)) return null;
            for (int i = 0; i < points.size() - 1; i++) {
                Vec3 a = points.get(i), b = points.get(i + 1);
                double dx = b.x - a.x, dz = b.z - a.z, t = Mth.clamp(((px - a.x) * dx + (pz - a.z) * dz) / (dx * dx + dz * dz), 0, 1), ox = px - a.x - t * dx, oz = pz - a.z - t * dz;
                // Two columns beside each other lie as far off as each other: a hair decides neither.
                if (ox * ox + oz * oz >= least - 1e-6) continue;
                least = ox * ox + oz * oz;
                along = i + t;
                any = true;
            }
            return any ? new double[] {along, Math.sqrt(least)} : null;
        }

        /** Which of its points that is next to; of two as near to it the further one, for all of a row alike. */
        private int point(double along) {
            return Math.min(length(), (int) (along + 0.5 + 1e-6));
        }

        private int high(int point) {
            return Mth.floor(points.get(Math.clamp(point, 0, length())).y);
        }

        private int height(double along) {
            return high(point(along));
        }

        /** Whether that is the upper row at a step: there the stair goes, in place of the ground. */
        private boolean stair(int point) {
            return way.steps().isPresent() && step(point);
        }

        private boolean step(int point) {
            return high(point - 1) < high(point) || high(point + 1) < high(point);
        }

        /** The stair that is there, climbing along the way or back; null if none is. */
        BlockState stair(int x, int z) {
            double[] spot = spot(x, z, way.half());
            if (spot == null || !stair(point(spot[0]))) return null;
            int here = point(spot[0]);
            Vec3 up = high(here - 1) < high(here) ? points.get(here).subtract(points.get(here - 1)) : points.get(here).subtract(points.get(here + 1));
            return way.steps().get().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.getNearest(up.x, 0, up.z));
        }

        /** How high it is there, up to {@code by} blocks beside it; {@link Contour#NONE} elsewhere. */
        int height(int x, int z, double by) {
            double[] spot = spot(x, z, way.half() + by);
            return spot == null ? Contour.NONE : height(spot[0]);
        }

        /** How high it is there; {@link Contour#NONE} beside it. */
        public int height(int x, int z) {
            return height(x, z, 0);
        }

        boolean near(int x, int z, double by) {
            return spot(x, z, way.half() + by) != null;
        }

        boolean reaches(int x, int z) {
            return near(x, z, SHOULDER);
        }

        /** In which of its pieces a column is built. */
        int piece(int x, int z) {
            double[] spot = spot(x, z, way.half() + SHOULDER);
            return spot == null ? -1 : Math.min(boxes.size() - 1, (int) spot[0] / PIECE);
        }

        /** How high the land is there once it lies in it. */
        int shaped(int x, int z, int was) {
            double[] spot = spot(x, z, way.half() + SHOULDER);
            if (spot == null) return was;
            // The next column on each side is as high as it is: it runs in no ditch, and a stair lies in the land.
            int y = height(spot[0]), off = Math.max(0, (int) (spot[1] - way.half()));
            return Math.clamp(was, y - off, y + off);
        }

        /** Whether one sees the side of a column of it from the next one: in a bend a step is not one row across. */
        private boolean shows(int x, int z, int y) {
            return Direction.Plane.HORIZONTAL.stream().mapToInt(side -> height(x + side.getStepX(), z + side.getStepZ())).anyMatch(next -> next != Contour.NONE && next < y);
        }

        /** What of it lies there, where {@code roll} (0 to 1) says how soon it wears away. */
        BlockState on(int x, int z, float roll) {
            double[] spot = spot(x, z, way.half());
            if (spot != null && way.sill().isPresent() && (step(point(spot[0])) || shows(x, z, height(spot[0])))) return way.sill().get();
            if (spot == null || roll < way.worn() * spot[0] / length() && !stair(point(spot[0]) - 1) && !stair(point(spot[0]) + 1)) return null;
            return way.across().stream().filter(r -> spot[1] < r.half()).findFirst().flatMap(Way.Ring::block).orElse(null);
        }
    }

    /**
     * One for each lead of {@code place}, in the order of the file; one there is no room for has no length.
     *
     * @param drawn which template each part has
     * @param free  whether a box is open to it: in the place's own cell, within the chunks its start is seen from, off towns, highways, camps, larger places and buildings
     */
    static List<Walked> leads(Place place, Sites.Found site, int[] drawn, Ground ground, Land land, long dice, Predicate<BoundingBox> free) {
        List<Walked> all = new ArrayList<>();
        for (int i = 0; i < place.lead().size(); i++) all.add(new Walk(place, site, drawn, ground, land, Patches.dice(dice, i, 97, 0), free).lead(place.lead().get(i)));
        return List.copyOf(all);
    }

    /** One for each way between two of its parts, likewise. */
    static List<Walked> between(Place place, Sites.Found site, int[] drawn, Ground ground, Land land, long dice) {
        List<Walked> all = new ArrayList<>();
        for (int i = 0; i < place.tracks().size(); i++) all.add(new Walk(place, site, drawn, ground, land, Patches.dice(dice, i, 101, 0), box -> true).between(place.tracks().get(i)));
        return List.copyOf(all);
    }

    /** What they are built of; each is a piece of the place's structure. */
    static List<StructurePiece> pieces(Plan.Placed placed) {
        List<StructurePiece> all = new ArrayList<>();
        List<Walked> ways = placed.allWays();
        for (int i = 0; i < ways.size(); i++) for (int k = 0; k < ways.get(i).boxes.size(); k++) all.add(new TrackPiece(placed.id(), i, k, ways.get(i).boxes.get(k)));
        return all;
    }

    private static final class Walk {
        private final Place place;
        private final Sites.Found site;
        private final Rims rims;
        private final Ground ground;
        private final Land land;
        private final long dice;
        private final Predicate<BoundingBox> free;
        private Way way;
        private List<Vec3> points = new ArrayList<>();

        Walk(Place place, Sites.Found site, int[] drawn, Ground ground, Land land, long dice, Predicate<BoundingBox> free) {
            this.place = place;
            this.site = site;
            this.rims = new Rims(place, site.frame(), site.seats(), drawn);
            this.ground = ground;
            this.land = land;
            this.dice = dice;
            this.free = free;
        }

        Walked lead(Place.Lead lead) {
            way = land.way(lead.way());
            if (way == null || way.half() == 0) return none();
            Direction out = site.frame().turn().rotate(lead.side());
            points.add(door(lead.from().get(0), lead.from().get(1), lead.side(), out));
            int heading = index(out), most = lead.length().getLast(), length = lead.length().getFirst() + (int) (Patches.roll(dice, 0) * (most - lead.length().getFirst() + 1));
            int target = lead.turn().map(d -> index(site.frame().turn().rotate(d))).orElse(heading + (Patches.roll(dice, 1) < 0.5f ? 4 : -4));
            boolean on = true;
            for (int left = lead.straight(); left > 0 && on; left -= STRETCH) on = go(heading * SIXTEENTH, Math.min(left, STRETCH), true);
            List<Vec3> door = points;
            onward(heading, target, length, most, on);
            // Where that comes to nothing, before a pond, it turns off to one side right behind the door, or to the other.
            int first = Math.floorMod(target - heading, WAYS) > WAYS / 2 ? -WAYS / 4 : WAYS / 4;
            for (int turn = first, n = 0; n < 2 && on && length() < LEAST; turn = -turn, n++) {
                points = new ArrayList<>(door);
                onward(Math.floorMod(heading + turn, WAYS), Math.floorMod(heading + turn, WAYS), length, most, go((heading + turn) * SIXTEENTH, STRETCH, true));
            }
            return length() < LEAST ? none() : walked(lead.beside().map(land::way).map(Way::beside).orElse(List.of()));
        }

        /** Goes on with the land for {@code length} blocks in all, or up to {@code most} to a path of the land; and back to where no water is before it, and to land of ours if enough of it is left. */
        private void onward(int heading, int target, int length, int most, boolean on) {
            Vec3 goal = null;
            while (on && length() < length) {
                // Half way it may see a path of the land, and goes there.
                if (goal == null && 2 * length() >= length && (goal = path()) != null) length = most;
                int turned = next(heading, goal == null ? target : index(goal), STRETCH, goal != null);
                on = turned != Integer.MIN_VALUE;
                heading = turned;
                for (int i = Math.max(0, points.size() - STRETCH); goal != null && i < points.size(); i++) if (land.path(Mth.floor(points.get(i).x), Mth.floor(points.get(i).z)) < ON_PATH) {
                    back(i + 1);
                    on = false;
                }
            }
            while (length() >= LEAST && (shore() || length() >= LEAST + STRETCH && foreign())) back(points.size() - STRETCH);
        }

        Walked between(Place.Track track) {
            way = land.way(track.way());
            if (way == null || way.half() == 0) return none();
            Direction from = side(track.from()), to = side(track.to());
            Vec3 end = door(track.to(), to), before = end.add(2.5 * to.getStepX(), 0, 2.5 * to.getStepZ());
            points.add(door(track.from(), from));
            int heading = index(from), most = 2 * (int) points.getFirst().distanceTo(end) + LEAST;
            boolean on = go(heading * SIXTEENTH, 2, true);
            while (on && flat(points.getLast(), before) > STRETCH) {
                int turned = length() > most ? Integer.MIN_VALUE : next(heading, index(before), STRETCH / 2, true);
                on = turned != Integer.MIN_VALUE;
                heading = turned;
            }
            on = on && to(before) && to(end) && Math.abs(points.getLast().y - end.y) <= 1;
            return on ? walked(List.of()) : none();
        }

        private boolean to(Vec3 there) {
            Vec3 at = points.getLast();
            double far = flat(at, there);
            return far < 0.5 || go(Math.atan2(there.z - at.z, there.x - at.x), (int) Math.round(far), false);
        }

        private Walked none() {
            return new Walked(way == null ? new Way(List.of(), Optional.empty(), Optional.empty(), 0, List.of(), List.of()) : way, List.of(), List.of(), List.of());
        }

        private int length() {
            return points.size() - 1;
        }

        private static double flat(Vec3 a, Vec3 b) {
            return Math.hypot(a.x - b.x, a.z - b.z);
        }

        private static int index(Direction way) {
            return (way.get2DDataValue() + 1) * 4 & WAYS - 1;
        }

        /** The way to {@code there} from where one is. */
        private int index(Vec3 there) {
            return Math.floorMod((int) Math.round(Math.atan2(there.z - points.getLast().z, there.x - points.getLast().x) / SIXTEENTH), WAYS);
        }

        /** On which side of its part a door is. */
        private Direction side(List<Integer> door) {
            Place.Part part = place.parts().get(door.get(0));
            int x = door.get(1), z = door.get(2);
            return site.frame().turn().rotate(x == 0 ? Direction.WEST : x == part.wide() - 1 ? Direction.EAST : z == 0 ? Direction.NORTH : Direction.SOUTH);
        }

        private Vec3 door(List<Integer> door, Direction out) {
            Place.Part part = place.parts().get(door.get(0));
            Direction side = Direction.Plane.HORIZONTAL.stream().filter(d -> site.frame().turn().rotate(d) == out).findFirst().orElseThrow();
            return door(part.at().getX() + door.get(1), part.at().getZ() + door.get(2), side, out);
        }

        /** The middle of its first column's outer edge; of one of an even width it lies between that column and the next to the east or south, as the place is told. */
        private Vec3 door(int x, int z, Direction side, Direction out) {
            Frame frame = site.frame();
            Direction aside = frame.turn().rotate(side.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH);
            double by = Math.round(2 * way.half()) % 2 == 0 ? 0.5 : 0;
            int wx = frame.x(x, z), wz = frame.z(x, z), edge = rims.shaped(wx, wz, site.bank(), 0);
            return new Vec3(wx + 0.5 + 0.5 * out.getStepX() + by * aside.getStepX(), !rims.holds(wx, wz) || edge == Contour.NONE ? site.y() : edge, wz + 0.5 + 0.5 * out.getStepZ() + by * aside.getStepZ());
        }

        /** How high the ground is that it is laid on: beside the place that is shaped already. */
        private int floor(double x, double z) {
            int bx = Mth.floor(x), bz = Mth.floor(z);
            return rims.shaped(bx, bz, site.bank(), ground.floor(bx, bz));
        }

        /**
         * One stretch more, in one of five directions: that in which it climbs least before that which leads to {@code target},
         * or the other way round if it is {@code bound} for somewhere. Which it was, or {@link Integer#MIN_VALUE} if there is none.
         */
        private int next(int heading, int target, int blocks, boolean bound) {
            record Try(int heading, double cost) {}
            Vec3 at = points.getLast();
            List<Try> all = new ArrayList<>();
            for (int turn = -2; turn <= 2; turn++) {
                int way = Math.floorMod(heading + turn, WAYS), off = Math.floorMod(way - target, WAYS);
                double climb = Math.abs(floor(at.x + blocks * Math.cos(way * SIXTEENTH), at.z + blocks * Math.sin(way * SIXTEENTH)) - at.y);
                all.add(new Try(way, (bound ? 0.4 : 1.5) * climb + (bound ? 1.5 : 0.6) * Math.min(off, WAYS - off) + (turn == 0 ? 0 : Math.abs(turn) == 1 ? 0.5 : 1.6) + 0.4 * Patches.roll(Patches.dice(dice, length(), 103, turn), 0)));
            }
            all.sort(Comparator.comparingDouble(Try::cost));
            // Not into a corner, if another way goes on from there.
            int dead = Integer.MIN_VALUE, from = points.size();
            for (Try t : all) {
                if (!go(t.heading * SIXTEENTH, blocks, true)) continue;
                int reached = points.size();
                boolean on = IntStream.rangeClosed(-2, 2).anyMatch(turn -> go((t.heading + turn) * SIXTEENTH, blocks, true));
                back(on ? reached : from);
                if (on) return t.heading;
                if (dead == Integer.MIN_VALUE) dead = t.heading;
            }
            if (dead != Integer.MIN_VALUE) go(dead * SIXTEENTH, blocks, true);
            return dead;
        }

        /** Goes so many blocks that way, if the land lets one: never more than one up or down in two, dry all across, off its own houses (or up to a door), and off what is not {@link #free}. */
        private boolean go(double angle, int blocks, boolean off) {
            boolean stairs = way.steps().isPresent(), along = Math.abs(Math.sin(2 * angle)) < 1e-6;
            double dx = along ? Math.round(Math.cos(angle)) : Math.cos(angle), dz = along ? Math.round(Math.sin(angle)) : Math.sin(angle), half = way.half();
            int from = points.size();
            for (int n = 1; n <= blocks; n++) {
                Vec3 last = points.getLast();
                double x = last.x + dx, z = last.z + dz;
                int here = floor(x, z), after = floor(x + dx, z + dz), y = (int) last.y;
                if (here == Contour.NONE || wet(last, dx, dz, 1)) return back(from);
                // It climbs where the ground goes on climbing, not over each bump; and where a stair is to lie a block before it and one behind go the same way.
                int up = Integer.signum(here - y);
                boolean may = !stairs || along && n < blocks && points.size() > 1 && points.get(points.size() - 2).distanceToSqr(last.x - dx, last.y, last.z - dz) < 1e-6;
                if (up != 0 && may && level(2) && (Math.abs(here - y) > 1 || after != Contour.NONE && Integer.signum(after - y) == up)) y += up;
                if (Math.abs(here - y) > (from <= 2 * STRETCH ? DIG + 1 : DIG)) return back(from);
                points.add(new Vec3(x, y, z));
                // Not along the walls of the place.
                if (off && points.size() > STRETCH) for (int aside = -1; aside <= 1; aside += 2) if (rims.holds(Mth.floor(x - aside * dz * (half + 1)), Mth.floor(z + aside * dx * (half + 1)))) return back(from);
            }
            Vec3 end = points.getLast();
            for (int i = 0; i < points.size() - 3 * STRETCH; i++) if (flat(points.get(i), end) < 2 * half + SHOULDER) return back(from);
            return free.test(box(from - 1, points.size() - 1)) || back(from);
        }

        private boolean back(int to) {
            points = new ArrayList<>(points.subList(0, to));
            return false;
        }

        /** Whether there is water in any column it takes in the next {@code blocks} from there: all across, not under its middle alone. */
        private boolean wet(Vec3 from, double dx, double dz, int blocks) {
            double half = way.half(), tx = from.x + blocks * dx, tz = from.z + blocks * dz;
            for (int x = Mth.floor(Math.min(from.x, tx) - half); x <= Mth.floor(Math.max(from.x, tx) + half); x++) for (int z = Mth.floor(Math.min(from.z, tz) - half); z <= Mth.floor(Math.max(from.z, tz) + half); z++) {
                double px = x + 0.5 - from.x, pz = z + 0.5 - from.z, on = Mth.clamp(px * dx + pz * dz, 0, blocks);
                if (Mth.square(px - on * dx) + Mth.square(pz - on * dz) < half * half - 1e-6 && !rims.holds(x, z) && ground.wet(x, z)) return true;
            }
            return false;
        }

        /** Whether it would come to water if it went on as it goes. */
        private boolean shore() {
            Vec3 end = points.getLast(), last = points.get(points.size() - 2);
            return wet(end, end.x - last.x, end.z - last.z, SHORE);
        }

        /** Whether any of its last points lies in land that is not ours. */
        private boolean foreign() {
            return points.subList(points.size() - STRETCH, points.size()).stream().anyMatch(p -> !land.ours(Mth.floor(p.x), Mth.floor(p.z)));
        }

        /** Whether its last {@code blocks} are level. */
        private boolean level(int blocks) {
            return points.size() < blocks || points.subList(points.size() - blocks, points.size()).stream().allMatch(p -> p.y == points.getLast().y);
        }

        private BoundingBox box(int from, int to) {
            double by = way.half() + SHOULDER;
            int minX = Integer.MAX_VALUE, minY = minX, minZ = minX, maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
            for (Vec3 p : points.subList(from, to + 1)) {
                minX = Math.min(minX, Mth.floor(p.x - by));
                maxX = Math.max(maxX, Mth.floor(p.x + by));
                minZ = Math.min(minZ, Mth.floor(p.z - by));
                maxZ = Math.max(maxZ, Mth.floor(p.z + by));
                minY = Math.min(minY, (int) p.y);
                maxY = Math.max(maxY, (int) p.y);
            }
            return new BoundingBox(minX, minY - SHOULDER, minZ, maxX, maxY + SHOULDER + 1, maxZ);
        }

        /** The nearest spot of a path of the land's own in sight; null if there is none. */
        private Vec3 path() {
            Vec3 at = points.getLast();
            if (Float.isNaN(land.path(Mth.floor(at.x), Mth.floor(at.z)))) return null;
            for (int far = STRETCH; far <= IN_SIGHT; far += STRETCH) for (int i = 0; i < WAYS; i++) {
                double x = at.x + far * Math.cos(i * SIXTEENTH), z = at.z + far * Math.sin(i * SIXTEENTH);
                if (land.path(Mth.floor(x), Mth.floor(z)) < ON_PATH) return new Vec3(x, 0, z);
            }
            return null;
        }

        private Walked walked(List<Way.Beside> more) {
            List<BoundingBox> boxes = new ArrayList<>();
            for (int s = 0; s < length(); s += PIECE) boxes.add(box(s, Math.min(length(), s + PIECE)));
            Walked bare = new Walked(way, List.copyOf(points), List.of(), List.copyOf(boxes));
            List<Stop> stops = new ArrayList<>();
            // What is told of this lead alone goes before what grows along all of its kind.
            List<Way.Beside> all = new ArrayList<>(more);
            all.addAll(way.beside());
            for (int k = 0; k < all.size(); k++) {
                Way.Beside its = all.get(k);
                for (int n = 0, s = its.first(); n < its.most() && s < length(); n++, s += its.every()) {
                    long roll = Patches.dice(dice, k, 107, n);
                    if (Patches.roll(roll, 0) >= its.chance()) continue;
                    Vec3 at = points.get(s), next = points.get(s + 1);
                    double ax = at.z - next.z, az = next.x - at.x;
                    // The side to its right is the lower one, or the higher.
                    int falls = Integer.signum(IntStream.rangeClosed(1, 3).map(far -> 3 * far).map(far -> floor(at.x + far * ax, at.z + far * az) - floor(at.x - far * ax, at.z - far * az)).sum());
                    if (falls == 0) falls = Patches.roll(roll, 1) < 0.5f ? 1 : -1;
                    int first = its.side() == Way.Side.LOW ? -falls : falls;
                    for (int aside : new int[] {first, -first}) {
                        double ox = aside * ax, oz = aside * az;
                        int x = Mth.floor(at.x + its.off() * ox), z = Mth.floor(at.z + its.off() * oz);
                        // Where a bend of the way itself lies there, or water, or something that goes before it (moss where a stone is to stand), it stands on the other side.
                        if (rims.holds(x, z) || bare.near(x, z, 0) || ground.wet(x, z) || stops.stream().anyMatch(o -> o.x() == x && o.z() == z)) continue;
                        stops.add(new Stop(x, z, s, its, n, Direction.getNearest(-ox, 0, -oz)));
                        if (its.side() != Way.Side.BOTH) break;
                    }
                }
            }
            return new Walked(way, bare.points, List.copyOf(stops), bare.boxes);
        }
    }
}
