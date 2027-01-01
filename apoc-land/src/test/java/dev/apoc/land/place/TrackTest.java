package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where leads and the ways between houses run, on ground made up as a function. */
class TrackTest {
    private static final ResourceLocation WAY = ResourceLocation.parse("test:way"), STAIRS = ResourceLocation.parse("test:stairs"), STONES = ResourceLocation.parse("test:stones"), EDGED = ResourceLocation.parse("test:edged");
    /** Two wide, of the land's own ground; and stones beside it that count to three. */
    private static final Way PATH = new Way(List.of(new Way.Ring(Optional.empty(), 1, Optional.empty())), Optional.empty(), Optional.empty(), 0, List.of(), List.of());
    private static Way stairs, edged;
    private static final Way COUNT = new Way(List.of(), Optional.empty(), Optional.empty(), 0, List.of(new Way.Beside(List.of(), 2.5f, Way.Side.HIGH, 8, 16, 1, Map.of("says", List.of("one", "two", "three")))), List.of());

    private static final class Land implements Track.Land {
        private final IntBinaryOperator path;
        private final Predicate<BlockPos> ours;

        Land(IntBinaryOperator path) {
            this(path, at -> true);
        }

        Land(IntBinaryOperator path, Predicate<BlockPos> ours) {
            this.path = path;
            this.ours = ours;
        }

        @Override
        public boolean ours(int x, int z) {
            return ours.test(new BlockPos(x, 0, z));
        }

        @Override
        public Way way(ResourceLocation id) {
            return id.equals(WAY) ? PATH : id.equals(STAIRS) ? stairs : id.equals(EDGED) ? edged : COUNT;
        }

        @Override
        public float path(int x, int z) {
            return path == null ? Float.NaN : path.applyAsInt(x, z);
        }
    }

    private static Place with(Place place, List<Place.Lead> leads, List<Place.Track> tracks) {
        return new Place(place.size(), place.weights(), place.site(), place.parts(), place.trees(), leads, place.heralds(), tracks, place.views(), place.quiet(), place.kin(), place.ropes(), place.air(), place.heard(), place.rooms());
    }

    @BeforeAll
    static void blocks() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        stairs = new Way(PATH.across(), Optional.of(Blocks.STONE_STAIRS.defaultBlockState()), Optional.empty(), 0, List.of(), List.of());
        edged = new Way(List.of(new Way.Ring(Optional.of(Blocks.STONE.defaultBlockState()), 3.5f, Optional.empty())), Optional.empty(), Optional.of(Blocks.SNOW_BLOCK.defaultBlockState()), 0.5f, List.of(), List.of());
    }

    /** A house 20 by 20 with its door in the south, and a lead that turns east there. */
    private static Track.Walked lead(Rotation turn, IntBinaryOperator height, IntBinaryOperator path, Predicate<BoundingBox> free) {
        return lead(WAY, turn, height, new Land(path), free);
    }

    private static Track.Walked lead(ResourceLocation way, Rotation turn, IntBinaryOperator height, Land land, Predicate<BoundingBox> free) {
        Place place = with(Made.level(30).part(0, 0, 20, 20, Place.Seat.ONE).place(), List.of(new Place.Lead(way, List.of(9, 19), Direction.SOUTH, 4, Optional.of(Direction.EAST), List.of(40, 60), Optional.of(STONES))), List.of());
        Sites.Found site = new Sites.Found(new Frame(0, 0, 20, 20, turn), new int[] {height.applyAsInt(10, 10)}, 0, 4);
        return Track.leads(place, site, new int[1], Made.ground(height), land, 5, free).getFirst();
    }

    /** Uphill is where the house's north is: a slope that falls away from its door, one in four, with bumps in it. */
    private static IntBinaryOperator slope(Rotation turn) {
        Direction up = turn.rotate(Direction.NORTH);
        return (x, z) -> (int) Math.floor(100 + ((x - 10) * up.getStepX() + (z - 10) * up.getStepZ()) / 4.0 + Math.sin(x * 0.3) + Math.cos(z * 0.25));
    }

    @Test
    void aLeadGoesAlongTheSlope() {
        for (Rotation turn : Rotation.values()) {
            Track.Walked its = lead(turn, slope(turn), null, box -> true);
            List<Vec3> line = its.points();
            assertTrue(its.length() >= 40 && its.length() <= 60, turn + ": it is " + its.length() + " long");
            Direction out = turn.rotate(Direction.SOUTH), aside = turn.rotate(Direction.EAST);
            Vec3 door = line.getFirst(), four = line.get(4), end = line.getLast();
            assertEquals(4, (four.x - door.x) * out.getStepX() + (four.z - door.z) * out.getStepZ(), 1e-6, turn + ": straight out of the door");
            assertTrue((end.x - door.x) * aside.getStepX() + (end.z - door.z) * aside.getStepZ() > 20, turn + ": it ends at " + end + ", the door is at " + door);
            for (int i = 1; i < line.size(); i++) {
                assertTrue(Math.abs(line.get(i).y - line.get(i - 1).y) <= 1 && (i < 2 || Math.abs(line.get(i).y - line.get(i - 2).y) <= 1), turn + ": it climbs more than one in two at " + line.get(i));
                assertTrue(Math.abs(line.get(i).y - slope(turn).applyAsInt((int) Math.floor(line.get(i).x), (int) Math.floor(line.get(i).z))) <= 3, turn + ": far off the land at " + line.get(i));
            }
            // Three stones on the side where the land rises, the nearest saying one.
            assertEquals(List.of(0, 1, 2), its.stops().stream().map(Track.Stop::n).toList());
            Direction up = turn.rotate(Direction.NORTH);
            for (Track.Stop stop : its.stops()) {
                // The first may stand where it still goes straight down.
                if (stop.n() == 0) continue;
                Vec3 by = new Vec3(stop.x() + 0.5, 0, stop.z() + 0.5).subtract(line.get(stop.along()).multiply(1, 0, 1));
                assertTrue(by.x * up.getStepX() + by.z * up.getStepZ() > 1, "a stone at " + stop + " stands on the wrong side");
                assertTrue(by.x * stop.faces().getStepX() + by.z * stop.faces().getStepZ() < -1, "a stone at " + stop + " looks away from the way");
            }
        }
    }

    /**
     * One with stairs climbs as often as the land asks for, and each time over a straight row of them, two wide as it is, that looks up:
     * on land that falls to the side, away from the door and across.
     */
    @Test
    void aStairIsAStraightRow() {
        int climbs = 0;
        for (Rotation turn : Rotation.values()) for (int lie = 0; lie < 3; lie++) {
            int l = lie;
            IntBinaryOperator land = l == 0 ? slope(turn) : l == 1 ? (x, z) -> 100 + Math.floorDiv(x + z, 6) : (x, z) -> 100 + (int) Math.floor(6 * Math.sin(x * 0.07 + turn.ordinal()) + 6 * Math.cos(z * 0.06));
            Track.Walked its = lead(STAIRS, turn, land, new Land(null), box -> true);
            List<Vec3> line = its.points();
            Map<Integer, List<BlockPos>> rows = new HashMap<>();
            for (int x = -80; x < 100; x++) for (int z = -80; z < 100; z++) {
                BlockState stair = its.stair(x, z);
                if (stair == null) continue;
                int y = its.height(x, z, 0);
                Direction up = stair.getValue(StairBlock.FACING);
                assertEquals(StairsShape.STRAIGHT, stair.getValue(StairBlock.SHAPE));
                assertEquals(y - 1, its.height(x - up.getStepX(), z - up.getStepZ(), 0), turn + ": before the stair at " + x + ", " + z);
                assertEquals(y, its.height(x + up.getStepX(), z + up.getStepZ(), 0), turn + ": behind the stair at " + x + ", " + z);
                // The land beside it is as high as its top, however low it was.
                for (Direction side : List.of(up.getClockWise(), up.getCounterClockWise())) if (its.height(x + side.getStepX(), z + side.getStepZ(), 0) == Contour.NONE) assertEquals(y, its.shaped(x + side.getStepX(), z + side.getStepZ(), y - 5));
                int px = x, pz = z;
                rows.computeIfAbsent(IntStream.range(0, line.size()).boxed().min(Comparator.comparingDouble(i -> Math.hypot(line.get(i).x - px - 0.5, line.get(i).z - pz - 0.5) - i * 1e-6)).orElseThrow(), k -> new ArrayList<>()).add(new BlockPos(x, y, z));
            }
            int here = (int) IntStream.range(1, line.size()).filter(i -> line.get(i).y != line.get(i - 1).y).count();
            assertEquals(here, rows.size(), turn + ", land " + lie + ": stairs at " + rows + " on " + line);
            assertTrue(rows.values().stream().allMatch(row -> row.size() == 2 && row.getFirst().distManhattan(row.getLast()) == 1), turn + ", land " + lie + ": " + rows);
            climbs += here;
        }
        assertTrue(climbs > 20, "only " + climbs + " climbs in all");
    }

    /** One without stairs, whose steps are edged: the edge lies wherever one sees the side of a column, though the way be worn away there, and nowhere on the level. */
    @Test
    void aBareStepIsEdged() {
        int edged = 0, level = 0;
        for (Rotation turn : Rotation.values()) for (int lie = 0; lie < 3; lie++) {
            int l = lie;
            IntBinaryOperator land = l == 0 ? slope(turn) : l == 1 ? (x, z) -> 100 + Math.floorDiv(x + z, 6) : (x, z) -> 100 + (int) Math.floor(6 * Math.sin(x * 0.07 + turn.ordinal()) + 6 * Math.cos(z * 0.06));
            Track.Walked its = lead(EDGED, turn, land, new Land(null), box -> true);
            for (int x = -80; x < 100; x++) for (int z = -80; z < 100; z++) {
                int y = its.height(x, z), px = x, pz = z;
                BlockState on = its.on(x, z, 1);
                if (y == Contour.NONE) {
                    assertNull(on, turn + ": something lies beside it at " + x + ", " + z);
                    continue;
                }
                assertTrue(on.is(Blocks.STONE) || on.is(Blocks.SNOW_BLOCK), turn + ": " + on);
                if (Direction.Plane.HORIZONTAL.stream().map(side -> its.height(px + side.getStepX(), pz + side.getStepZ())).anyMatch(next -> next != Contour.NONE && next < y)) {
                    edged++;
                    assertTrue(on.is(Blocks.SNOW_BLOCK) && its.on(x, z, 0).is(Blocks.SNOW_BLOCK), turn + ", land " + lie + ": one sees the side of " + on + " at " + x + ", " + z);
                } else if (BlockPos.betweenClosedStream(x - 3, 0, z - 3, x + 3, 0, z + 3).mapToInt(p -> its.height(p.getX(), p.getZ())).allMatch(next -> next == Contour.NONE || next == y)) {
                    level++;
                    assertTrue(on.is(Blocks.STONE), turn + ", land " + lie + ": an edge on the level at " + x + ", " + z);
                }
            }
        }
        assertTrue(edged > 40 && level > 40, edged + " columns on an edge, " + level + " on the level");
    }

    /** Each column of it, and of the land that is made to meet it, is built once, in a piece whose box it lies in. */
    @Test
    void eachColumnIsOfOnePiece() {
        Track.Walked its = lead(Rotation.NONE, slope(Rotation.NONE), null, box -> true);
        int laid = 0;
        for (int x = -10; x < 90; x++) for (int z = -10; z < 90; z++) {
            int piece = its.piece(x, z), height = its.height(x, z, 0);
            if (height != Contour.NONE) laid++;
            if (height != Contour.NONE) assertTrue(piece >= 0, "no piece has " + x + ", " + z);
            if (piece < 0) {
                assertEquals(77, its.shaped(x, z, 77));
                continue;
            }
            BoundingBox box = its.boxes().get(piece);
            assertTrue(box.intersects(x, z, x, z), x + ", " + z + " is not in " + box);
            for (int[] by : new int[][] {{1, 0}, {0, 1}}) if (its.piece(x + by[0], z + by[1]) >= 0) {
                int land = slope(Rotation.NONE).applyAsInt(x, z), beside = slope(Rotation.NONE).applyAsInt(x + by[0], z + by[1]);
                assertTrue(Math.abs(its.shaped(x, z, land) - its.shaped(x + by[0], z + by[1], beside)) <= 2, "a wall is left at " + x + ", " + z);
            }
        }
        assertTrue(laid >= 2 * its.length() - 2 && laid <= 2.6 * its.length(), laid + " columns for " + its.length() + " blocks");
    }

    @Test
    void itEndsBeforeWhatIsInTheWay() {
        // The sea in the east: Made's lies at 62.
        Track.Walked shore = lead(Rotation.NONE, (x, z) -> x > 40 ? 55 : 70, null, box -> true);
        Vec3 end = shore.points().getLast(), on = end.add(end.subtract(shore.points().get(shore.length() - 1)).scale(8));
        assertTrue(shore.length() >= 16 && shore.points().stream().allMatch(p -> p.x < 41) && on.x < 41, "it goes on to " + end + " and would to " + on);
        assertEquals(0, lead(Rotation.NONE, (x, z) -> x > 14 || z > 29 || x < 4 ? 55 : 70, null, box -> true).length(), "so short it says nothing");
        // A pond right before the door: it turns off to one side of it.
        Track.Walked by = lead(Rotation.NONE, (x, z) -> z > 27 ? 55 : 70, null, box -> true);
        assertTrue(by.length() >= 16 && by.points().stream().allMatch(p -> p.z < 28), "before the pond it goes " + by.points());
        Track.Walked kept = lead(Rotation.NONE, (x, z) -> 70, null, box -> box.maxX() < 40);
        assertTrue(kept.length() >= 16 && kept.boxes().stream().allMatch(b -> b.maxX() < 40), "it takes " + kept.boxes());
        assertEquals(0, lead(Rotation.NONE, (x, z) -> 70, null, box -> false).length());
        // A cliff right before the door.
        assertEquals(0, lead(Rotation.NONE, (x, z) -> z > 22 ? 90 : 70, null, box -> true).length());
    }

    /** Along a shore it keeps dry on both sides, whichever of them the water is on, and there is none right before its end; and the stones beside it stand on dry land too, on its other side if need be. */
    @Test
    void itIsDryAllAcross() {
        int some = 0, stones = 0, wanted = 0;
        for (Rotation turn : Rotation.values()) for (int off = 14; off < 30; off++) for (int wave = 0; wave < 3; wave++) {
            Direction out = turn.rotate(Direction.SOUTH), aside = turn.rotate(Direction.EAST);
            int far = off, high = wave;
            IntBinaryOperator land = (x, z) -> (x - 10) * out.getStepX() + (z - 10) * out.getStepZ() > far + high * Math.sin(((x - 10) * aside.getStepX() + (z - 10) * aside.getStepZ()) * 0.3) ? 55 : 70;
            Track.Walked its = lead(WAY, turn, land, new Land(null), box -> true);
            if (its.length() == 0) continue;
            some++;
            stones += its.stops().size();
            wanted += Math.min(3, (its.length() + 7) / 16);
            for (Track.Stop stop : its.stops()) assertTrue(land.applyAsInt(stop.x(), stop.z()) > Made.SEA && its.height(stop.x(), stop.z(), 0) == Contour.NONE, turn + ", the water " + off + " off by waves of " + wave + ": " + stop + " stands in it, or on the way");
            Vec3 end = its.points().getLast(), on = end.add(end.subtract(its.points().get(its.length() - 1)).scale(8));
            for (int x = -90; x < 110; x++) for (int z = -90; z < 110; z++) {
                if (its.height(x, z, 0) == Contour.NONE) continue;
                assertTrue(land.applyAsInt(x, z) > Made.SEA, turn + ", the water " + off + " off by waves of " + wave + ": it lies in it at " + x + ", " + z);
            }
            for (int i = 0; i <= 8; i++) for (double by : new double[] {-0.5, 0.5}) {
                Vec3 at = end.lerp(on, i / 8.0).add(by * (on.z - end.z) / 8, 0, by * (end.x - on.x) / 8);
                assertTrue(land.applyAsInt((int) Math.floor(at.x), (int) Math.floor(at.z)) > Made.SEA, turn + ", the water " + off + " off by waves of " + wave + ": it ends before it, at " + end);
            }
        }
        assertTrue(some > 100, "only " + some + " leads");
        assertTrue(stones * 20 > wanted * 19, "beside them stand " + stones + " stones of " + wanted);
    }

    /** It ends where the land is one of ours, if sixteen blocks of it are left; if not it is there all the same. */
    @Test
    void itEndsInLandOfOurs() {
        Track.Walked all = lead(WAY, Rotation.NONE, (x, z) -> 70, new Land(null), box -> true), some = lead(WAY, Rotation.NONE, (x, z) -> 70, new Land(null, at -> at.getX() < 36), box -> true);
        assertTrue(all.points().getLast().x > 40, "it ends at " + all.points().getLast());
        assertTrue(some.length() >= 16 && some.points().subList(some.length() - 3, some.length() + 1).stream().allMatch(p -> p.x < 36), "it ends at " + some.points().getLast());
        assertEquals(all.points().subList(0, some.length() + 1), some.points());
        assertTrue(lead(WAY, Rotation.NONE, (x, z) -> 70, new Land(null, at -> false), box -> true).length() >= 16);
    }

    /** How near a column is to it is told right however far off that is asked: trees ask for some more blocks than it is itself built in. */
    @Test
    void nearIsAsNearAsItSays() {
        Track.Walked its = lead(Rotation.NONE, slope(Rotation.NONE), null, box -> true);
        for (double by : new double[] {0, 1.5, 3, 5.5, 9}) for (int x = -20; x < 100; x++) for (int z = 0; z < 90; z++) {
            double least = Double.MAX_VALUE;
            for (int i = 0; i < its.length(); i++) {
                Vec3 a = its.points().get(i).multiply(1, 0, 1), way = its.points().get(i + 1).multiply(1, 0, 1).subtract(a), at = new Vec3(x + 0.5, 0, z + 0.5).subtract(a);
                least = Math.min(least, at.distanceTo(way.scale(Math.clamp(at.dot(way) / way.lengthSqr(), 0, 1))));
            }
            if (Math.abs(least - by - 1) > 1e-3) assertEquals(least < by + 1, its.near(x, z, by), x + ", " + z + " is " + (least - 1) + " off its edge, asked for " + by);
        }
    }

    /** With a path of the land in sight it goes there and ends on it. */
    @Test
    void itMeetsAPathOfTheLand() {
        Track.Walked its = lead(Rotation.NONE, (x, z) -> 70, (x, z) -> Math.abs(z - 48), box -> true);
        assertEquals(48, its.points().getLast().z, 3, "it ends at " + its.points().getLast());
    }

    @Test
    void aTrackGoesFromDoorToDoor() {
        Place place = with(Made.level(8).part(0, 0, 10, 10, Place.Seat.OWN).part(30, 14, 10, 10, Place.Seat.OWN).place(), List.of(),
                List.of(new Place.Track(WAY, List.of(0, 9, 4), List.of(1, 0, 4)), new Place.Track(WAY, List.of(0, 4, 9), List.of(1, 4, 9))));
        for (Rotation turn : Rotation.values()) {
            Frame frame = new Frame(0, 0, 40, 24, turn);
            Sites.Found site = new Sites.Found(frame, new int[] {70, 73}, 0, 4);
            IntBinaryOperator height = (x, z) -> 70 + Math.clamp((turn == Rotation.NONE || turn == Rotation.CLOCKWISE_180 ? (turn == Rotation.NONE ? x : 39 - x) : turn == Rotation.CLOCKWISE_90 ? z : 39 - z) - 12, 0, 12) / 4;
            List<Track.Walked> tracks = Track.between(place, site, new int[2], Made.ground(height), new Land(null), 5);
            Track.Walked its = tracks.getFirst();
            assertTrue(its.length() >= 20 && its.length() < 40, turn + ": it is " + its.length() + " long");
            assertEquals(70, its.points().getFirst().y);
            assertEquals(73, its.points().getLast().y, 1);
            assertTrue(IntStream.range(1, its.points().size()).allMatch(i -> Math.abs(its.points().get(i).y - its.points().get(i - 1).y) <= 1));
            // The other goes round a house or not at all, never through it.
            Rims rims = new Rims(place, frame, site.seats(), new int[2]);
            for (Track.Walked t : tracks) assertTrue(t.points().stream().skip(1).limit(Math.max(0, t.length() - 1)).noneMatch(p -> rims.holds((int) Math.floor(p.x), (int) Math.floor(p.z))), turn + ": through a wall");
        }
    }
}
