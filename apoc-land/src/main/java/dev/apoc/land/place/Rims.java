package dev.apoc.land.place;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The edges of the buildings of a place as they lie in the world, and how high the land beside them may be. */
public final class Rims {
    /** The land is made to meet a place no further out than this. */
    public static final int BANK = 12;

    /** One outermost column of a building, the side it is on, and the height one walks at there. */
    record Column(int x, int z, int y, int part, Direction side) {}

    private record Part(BoundingBox box, List<Direction> walls) {
        /** Whether a wall stands there: at a corner it is the edge of the side round it too. */
        boolean walled(int x, int z) {
            return in(box, x, z) && walls.stream().anyMatch(side -> !in(box, x + side.getStepX(), z + side.getStepZ()));
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private final List<Column> columns = new ArrayList<>();

    /**
     * Those of {@code place}'s templates.
     *
     * @param seats the height of y 0 for each part; {@link Sites#OUT} for one left out
     * @param drawn which template each part has
     */
    public Rims(Place place, Frame frame, int[] seats, int[] drawn) {
        for (int i = 0; i < seats.length; i++) {
            Place.Part part = place.parts().get(i);
            if (seats[i] == Sites.OUT || part.templates().isEmpty()) continue;
            parts.add(new Part(frame.box(part.at().getX(), part.at().getZ(), part.wide(), part.deep(), 0, 0), part.walls().stream().map(frame.turn()::rotate).toList()));
            Place.Rim rim = part.templates().get(drawn[i]).rim();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int[] row = rim.row(side);
                for (int k = 0; k < row.length; k++) {
                    if (row[k] == Place.Rim.NONE || part.walls().contains(side)) continue;
                    int x = part.at().getX() + (side == Direction.EAST ? part.wide() - 1 : side == Direction.WEST ? 0 : k), z = part.at().getZ() + (side == Direction.SOUTH ? part.deep() - 1 : side == Direction.NORTH ? 0 : k);
                    columns.add(new Column(frame.x(x, z), frame.z(x, z), seats[i] + part.at().getY() + row[k], parts.size() - 1, frame.turn().rotate(side)));
                }
            }
        }
        // Where two of them stand wall to wall there is no land between.
        columns.removeIf(c -> holds(c.x + c.side.getStepX(), c.z + c.side.getStepZ()));
    }

    List<Column> columns() {
        return columns;
    }

    /** Whether the column is in one of the buildings. */
    public boolean holds(int x, int z) {
        for (Part p : parts) if (in(p.box, x, z)) return true;
        return false;
    }

    private static boolean in(BoundingBox box, int x, int z) {
        return x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
    }

    /**
     * How low and how high the land may be at a column outside, {@code {low, high}}: no more than {@code d} blocks over or
     * under any edge {@code d} blocks off. Null where it may be as it is: further than {@code bank} from all, or right behind a
     * wall. Where two edges ask for what excludes each other it is the mean.
     */
    public int[] range(int x, int z, int bank) {
        int[] asked = asked(x, z, bank);
        return asked == null ? null : Arrays.copyOf(asked, 2);
    }

    /** That, and how far off the nearest edge is that has a say there. */
    private int[] asked(int x, int z, int bank) {
        int low = Integer.MIN_VALUE, high = Integer.MAX_VALUE, nearest = bank;
        for (int p = 0; p < parts.size(); p++) {
            BoundingBox box = parts.get(p).box;
            int dx = x < box.minX() ? x - box.minX() : Math.max(0, x - box.maxX()), dz = z < box.minZ() ? z - box.minZ() : Math.max(0, z - box.maxZ());
            if (dx * dx + dz * dz >= (bank + 1) * (bank + 1)) continue;
            Direction side = Math.abs(dx) > Math.abs(dz) ? dx < 0 ? Direction.WEST : Direction.EAST : dz < 0 ? Direction.NORTH : Direction.SOUTH;
            if (parts.get(p).walls.contains(side)) continue;
            for (Column c : columns) {
                if (c.part != p) continue;
                int away = (int) Math.sqrt((x - c.x) * (x - c.x) + (z - c.z) * (z - c.z));
                if (away > bank) continue;
                nearest = Math.min(nearest, away);
                low = Math.max(low, c.y - away);
                high = Math.min(high, c.y + away);
            }
        }
        if (low == Integer.MIN_VALUE) return null;
        if (low > high) low = high = Math.floorDiv(low + high, 2);
        return new int[] {low, high, nearest};
    }

    /**
     * How high a column of land comes that was {@code top} high and is to lie from {@code low} to {@code high}, {@code away}
     * blocks off what it is to meet. It is raised or cut by a block at most for each that it lies inside the end of the
     * bank: so the bank runs out into the land, however steep that is, and a cliff stays where it was. Else earth would be
     * heaped up from its foot, as high as a house, and end there in a wall.
     */
    public static int met(int top, int low, int high, int away, int bank) {
        int most = Math.max(0, bank + 1 - away);
        return Math.clamp(Math.clamp(top, low, high), top - most, top + most);
    }

    /** How high dry land that was {@code top} high is once all is built: at the edge of a building as that is, outside as it is made to meet it ({@link Shaping}). {@link Integer#MIN_VALUE} in a building where nothing says it. */
    public int shaped(int x, int z, int bank, int top) {
        if (holds(x, z)) return parts.stream().anyMatch(p -> p.walled(x, z)) ? Integer.MIN_VALUE : columns.stream().filter(c -> c.x == x && c.z == z).mapToInt(Column::y).findFirst().orElse(Integer.MIN_VALUE);
        int[] asked = asked(x, z, bank);
        return asked == null ? top : met(top, asked[0], asked[1], asked[2], bank);
    }
}
