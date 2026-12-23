package dev.apoc.city.lost;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.util.function.IntBinaryOperator;
import mcjty.lostcities.api.LostChunkCharacteristics;
import mcjty.lostcities.api.MultiPos;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;

/**
 * How high each lot of a town lies, in levels of six blocks. The Lost Cities takes the height of the land there, whatever
 * it is next door, so that a town on a mountain has walls of eight levels across it, and one on a slope steps up and down
 * at every other lot. Here the streets follow the lie of the land at large, not its every bump, and climb by one level
 * between two crossings at most: where the land is steeper the upper ones are cut into it and the lower ones raised, half
 * and half. A lot is as high as the street its house looks on to, so what is left of a drop is behind the houses.
 */
public final class Levels {
    /** The most levels between two streets side by side. */
    public static final int STEP = 1;
    /** The highest level there is, how many chunks away the land can be and still matter, and how wide a bump is. */
    private static final int TOP = 8, FAR = (TOP - 1) / STEP, BUMP = 2;

    private Levels() {}

    /** The level of a chunk's streets, from those the land alone would give ({@code land}: of a chunk's x and z). */
    public static int eased(IntBinaryOperator land, int x, int z) {
        int low = TOP, high = 0;
        for (int dx = -FAR; dx <= FAR; dx++) for (int dz = -FAR; dz <= FAR; dz++) {
            int level = land.applyAsInt(x + dx, z + dz), away = STEP * Math.max(Math.abs(dx), Math.abs(dz));
            low = Math.min(low, level + away);
            high = Math.max(high, level - away);
        }
        return (low + high) / 2;
    }

    /** The land without its bumps: the mean of the chunks round one. */
    static int smooth(IntBinaryOperator land, int x, int z) {
        int sum = 0, side = 2 * BUMP + 1;
        for (int dx = -BUMP; dx <= BUMP; dx++) for (int dz = -BUMP; dz <= BUMP; dz++) sum += land.applyAsInt(x + dx, z + dz);
        return Math.floorDiv(2 * sum + side * side, 2 * side * side);
    }

    /** The level of a chunk, a street's or a lot's; {@code land}: what The Lost Cities makes of one. */
    public static int of(IDimensionInfo of, Land kept, IntBinaryOperator land, int x, int z) {
        IntBinaryOperator raw = (a, b) -> kept.heights.get(land, a, b);
        IntBinaryOperator smooth = (a, b) -> kept.smooth.get((c, d) -> smooth(raw, c, d), a, b);
        IntBinaryOperator street = (a, b) -> kept.streets.get((c, d) -> eased(smooth, c, d), a, b);
        return Fronts.planned(of, x, z) ? street.applyAsInt(x, z) : lot(of, street, x, z, 1, 1);
    }

    /** A level for each chunk asked about, small: every chunk of the world that is made comes by. Whoever is first with one is right. */
    static final class Kept {
        private static final byte NONE = Byte.MIN_VALUE;
        private final Long2ByteOpenHashMap levels = new Long2ByteOpenHashMap();

        Kept() {
            levels.defaultReturnValue(NONE);
        }

        /** Not worked out with the table locked: what does that asks for others. */
        int get(IntBinaryOperator of, int x, int z) {
            long key = ChunkPos.asLong(x, z);
            synchronized (levels) {
                byte known = levels.get(key);
                if (known != NONE) return known;
            }
            byte level = (byte) of.applyAsInt(x, z);
            synchronized (levels) {
                if (levels.size() >= Land.KEPT) levels.clear();
                byte first = levels.putIfAbsent(key, level);
                return first == NONE ? level : first;
            }
        }
    }

    /** The level of a lot of so many chunks: that of the widest road by it, and of several as wide the one that is nearest to the land's there. */
    private static int lot(IDimensionInfo of, IntBinaryOperator street, int x, int z, int across, int down) {
        int own = street.applyAsInt(x + across / 2, z + down / 2), best = own, widest = 0, off = Integer.MAX_VALUE;
        for (Direction side : Fronts.SIDES) {
            int width = Fronts.road(of, side, x, z, across, down);
            if (width == 0 || width < widest) continue;
            int level = along(of, street, side, x, z, across, down, width), away = Math.abs(level - own);
            if (width > widest || away < off) {
                best = level;
                off = away;
            }
            widest = width;
        }
        return best;
    }

    /** The level most of the road along a side has. */
    private static int along(IDimensionInfo of, IntBinaryOperator street, Direction side, int x, int z, int across, int down, int width) {
        Map<Integer, Integer> levels = new HashMap<>();
        for (ChunkPos c : beside(side, x, z, across, down)) if (Fronts.road(of, c) == width) levels.merge(street.applyAsInt(c.x, c.z), 1, Integer::sum);
        return levels.entrySet().stream().min((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey() - b.getKey() : b.getValue() - a.getValue()).orElseThrow().getKey();
    }

    /** The chunks along one side of a lot. */
    static List<ChunkPos> beside(Direction side, int x, int z, int across, int down) {
        ChunkPos from = new ChunkPos(side == Direction.EAST ? x + across : side == Direction.WEST ? x - 1 : x, side == Direction.SOUTH ? z + down : side == Direction.NORTH ? z - 1 : z);
        boolean northOrSouth = side.getAxis() == Direction.Axis.Z;
        return ChunkPos.rangeClosed(from, new ChunkPos(northOrSouth ? from.x + across - 1 : from.x, northOrSouth ? from.z : from.z + down - 1)).toList();
    }

    /** The level of a chunk of the town, as it is asked for by all but those who work it out. */
    public static int at(IDimensionInfo of, int x, int z) {
        return BuildingInfo.getCityLevel(new ChunkCoord(of.getType(), x, z), of);
    }

    /** The level of a building of several lots there. */
    static int several(IDimensionInfo of, int x, int z, int across, int down) {
        return lot(of, (a, b) -> at(of, a, b), x, z, across, down);
    }

    /** A building of several lots lies as high as the street before it: The Lost Cities takes the mean of its lots. */
    public static void level(LostChunkCharacteristics c, ChunkCoord chunk, IDimensionInfo of) {
        MultiPos part = c.multiPos;
        if (c.isCity && part != null && part.isMulti()) c.cityLevel = several(of, chunk.chunkX() - part.x(), chunk.chunkZ() - part.z(), part.w(), part.h());
    }
}
