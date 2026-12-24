package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Lot;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import mcjty.lostcities.worldgen.lost.cityassets.CompiledPalette;
import mcjty.lostcities.worldgen.lost.cityassets.Palette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The poles of the municipal radio: one in each square of so many chunks, where streets meet, in the corner between two of
 * them; there no door is and no shop has its sign. Where none meet in the square it stands at the edge of a street, by the
 * end of a lot, and before neither. It goes up last of all, in a column where nothing but weeds stood, and
 * nothing else in the town is another for it: no part of The Lost Cities' has it in it, so none of its dice fall otherwise.
 *
 * @param foot  what stands on the ground
 * @param pole  a length of the pole
 * @param head  the horns on top
 * @param high  how many lengths there are over the foot
 * @param every how many chunks each way have one
 */
public record Loudspeakers(Growth foot, Growth pole, Growth head, int high, int every) {
    static final Codec<Loudspeakers> CODEC = RecordCodecBuilder.create(i -> i.group(
            Growth.CODEC.fieldOf("foot").forGetter(Loudspeakers::foot),
            Growth.CODEC.fieldOf("pole").forGetter(Loudspeakers::pole),
            Growth.CODEC.fieldOf("head").forGetter(Loudspeakers::head),
            Codec.intRange(4, 24).fieldOf("high").forGetter(Loudspeakers::high),
            ExtraCodecs.POSITIVE_INT.fieldOf("every").forGetter(Loudspeakers::every)
    ).apply(i, Loudspeakers::new));

    /** For {@link Patches#dice}: no rule of the dressing's draws with it. */
    private static final int DICE = 31;
    /** Over a man's head there is nothing beside the pole but wires. */
    private static final int HEAD_ROOM = 3;
    /** How wide a road is that has a pavement ({@link Fronts#road}): the pole stands on that. */
    private static final int WIDE = 3;
    /** How far from the corner of the chunk, each way, a pole may stand: the best first. */
    private static final int[][] NARROW = {{2, 2}, {3, 2}, {2, 3}, {3, 3}, {1, 2}, {2, 1}, {1, 1}}, PAVED = {{1, 1}, {1, 2}, {2, 1}};
    /** On a straight street: how far from its side the lamps stand, on a narrow one and on a pavement; and where along it. */
    private static final int LAMPS = 4, KERB = 1;
    private static final int[] ALONG = {2, 13, 3, 12, 1, 14};
    /** How far to each side of the pole no door and no sign is; how high signs hang. */
    private static final int BESIDE = 2, SIGNS = 7;

    /** Puts up the pole of the square {@code here} is in, if this is the chunk it stands on: whether there is one now. */
    public boolean raise(WorldGenLevel level, IDimensionInfo of, ChunkPos here) {
        if (!here.equals(chunk(of, here))) return false;
        Lot lot = Lot.of(level, of, here);
        if (!lot.road() || lot.building()) return false;
        BlockPos at = place(level, of, here, lot.ground());
        if (at == null) return false;
        long dice = dice(of, here);
        for (int i = 0; i <= high + head.cells().size(); i++) level.setBlock(at.above(i), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        boolean up = foot.place(level, at, null, dice);
        for (int i = 1; i <= high; i++) up &= pole.place(level, at.above(i), null, dice);
        return up && head.place(level, at.above(high + 1), null, dice);
    }

    private static long dice(IDimensionInfo of, ChunkPos chunk) {
        return Patches.dice(of.getSeed(), chunk.x, DICE, chunk.z);
    }

    /**
     * The chunk that has the pole of the square {@code any} is in, as the streets are planned: one where some meet, or else one
     * on a straight street. Never one beside that of the next square; null if there is none.
     */
    @Nullable
    public ChunkPos chunk(IDimensionInfo of, ChunkPos any) {
        int x = Math.floorDiv(any.x, every), z = Math.floorDiv(any.z, every);
        ChunkPos own = meeting(of, x, z);
        List<ChunkPos> others = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            ChunkPos other = dx == 0 && dz == 0 ? null : meeting(of, x + dx, z + dz);
            if (other != null) others.add(other);
        }
        if (own != null && others.stream().noneMatch(o -> o.getChessboardDistance(own) <= 1 && dice(of, o) < dice(of, own))) return own;
        ChunkPos best = null;
        // Not in the first row or line, and so not beside one of the next square's that is on such a street as well.
        for (int i = 1; i < every; i++) for (int k = 1; k < every; k++) {
            ChunkPos c = new ChunkPos(x * every + i, z * every + k);
            if (along(of, c) == null || highway(of, c) || others.stream().anyMatch(o -> o.getChessboardDistance(c) <= 1)) continue;
            if (best == null || dice(of, c) < dice(of, best)) best = c;
        }
        return best;
    }

    /** The chunk of the {@code x}th square and the {@code z}th that streets meet on, one of them if there are more. */
    @Nullable
    private ChunkPos meeting(IDimensionInfo of, int x, int z) {
        ChunkPos best = null;
        for (int i = 0; i < every; i++) for (int k = 0; k < every; k++) {
            ChunkPos c = new ChunkPos(x * every + i, z * every + k);
            if (!corners(of, c).isEmpty() && !highway(of, c) && (best == null || dice(of, c) < dice(of, best))) best = c;
        }
        return best;
    }

    private static boolean highway(IDimensionInfo of, ChunkPos c) {
        return BuildingInfo.hasHighway(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile());
    }

    /** The sides of {@code c}, two by two, between which two of its streets meet; each as a number of 0 to 3. */
    private static List<Direction> corners(IDimensionInfo of, ChunkPos c) {
        if (Fronts.road(of, c) == 0) return List.of();
        List<Direction> found = new ArrayList<>();
        // Each corner by the side it is clockwise from: north-east by the north.
        for (Direction side : Fronts.SIDES) if (leads(of, c, side) && leads(of, c, side.getClockWise())) found.add(side);
        return found;
    }

    /** Which way the street over {@code c} runs, if it runs straight on; else null. */
    @Nullable
    private static Direction.Axis along(IDimensionInfo of, ChunkPos c) {
        if (Fronts.road(of, c) == 0) return null;
        List<Direction> open = Fronts.SIDES.stream().filter(side -> leads(of, c, side)).toList();
        return open.size() == 2 && open.get(0) == open.get(1).getOpposite() ? open.getFirst().getAxis() : null;
    }

    private static boolean leads(IDimensionInfo of, ChunkPos c, Direction side) {
        return Fronts.road(of, new ChunkPos(c.x + side.getStepX(), c.z + side.getStepZ())) > 0;
    }

    /** Where the foot goes; null if there is no room in any of the corners. */
    @Nullable
    private BlockPos place(WorldGenLevel level, IDimensionInfo of, ChunkPos here, int ground) {
        List<Direction> corners = corners(of, here);
        if (corners.isEmpty()) return beside(level, of, here, ground);
        int first = (int) Math.floorMod(dice(of, here) >>> 40, (long) corners.size());
        for (int n = 0; n < corners.size(); n++) {
            Direction one = corners.get((first + n) % corners.size()), other = one.getClockWise();
            int east = one.getStepX() + other.getStepX(), south = one.getStepZ() + other.getStepZ();
            for (int[] in : Fronts.road(of, here) >= WIDE ? PAVED : NARROW) {
                BlockPos at = here.getBlockAt(east > 0 ? 15 - in[0] : in[0], ground + 1, south > 0 ? 15 - in[1] : in[1]);
                if (room(level, at)) return at;
            }
        }
        return null;
    }

    /** The same on a street where none meet: in the line of its lamps. */
    @Nullable
    private BlockPos beside(WorldGenLevel level, IDimensionInfo of, ChunkPos here, int ground) {
        Direction.Axis way = along(of, here);
        if (way == null) return null;
        long dice = dice(of, here) >>> 40;
        int out = Fronts.road(of, here) >= WIDE ? KERB : LAMPS;
        for (int n = 0; n < 2 * ALONG.length; n++) {
            int on = ALONG[n / 2];
            boolean far = (n + dice & 1) == 0;
            int across = far ? 15 - out : out;
            BlockPos at = way == Direction.Axis.X ? here.getBlockAt(on, ground + 1, across) : here.getBlockAt(across, ground + 1, on);
            Direction wall = Direction.fromAxisAndDirection(way == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X, far ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            if (room(level, at) && !inTheWay(level, of, here, at, wall, out)) return at;
        }
        return null;
    }

    /** Whether a door, a gate or a sign is behind a pole that stands {@code out} blocks from the side {@code wall} of the chunk. */
    private static boolean inTheWay(WorldGenLevel level, IDimensionInfo of, ChunkPos here, BlockPos foot, Direction wall, int out) {
        Direction aside = wall.getClockWise();
        for (int side = -BESIDE; side <= BESIDE; side++) for (int d = 1; d <= out; d++) for (int y = 0; y < SIGNS; y++) {
            BlockPos at = foot.relative(wall, d).relative(aside, side).above(y);
            // What is over the edge of the chunk may not be made yet: that of the next street has a pole of its own to mind.
            if (new ChunkPos(at).equals(here) && kept(level.getBlockState(at))) return true;
        }
        ChunkPos next = new ChunkPos(here.x + wall.getStepX(), here.z + wall.getStepZ());
        if (!Lot.town(of, next)) return false;
        BuildingInfo house = Lot.plan(level, of, next);
        if (!house.isCity || !house.hasBuilding || !house.isValidFloor(0)) return false;
        // The house may be made after the street: as it is drawn.
        BuildingPart part = house.getFloor(0);
        Palette own = part.getLocalPalette(level);
        CompiledPalette palette = own == null ? house.getCompiledPalette() : new CompiledPalette(house.getCompiledPalette(), own);
        for (int side = -BESIDE; side <= BESIDE; side++) for (int d = 1; d <= BESIDE; d++) for (int y = 0; y < Math.min(SIGNS, part.getSliceCount()); y++) {
            BlockPos at = foot.relative(wall, out + d).relative(aside, side);
            if (!new ChunkPos(at).equals(next)) continue;
            BlockState drawn = palette.get(part.getPaletteChar(at.getX() & 15, y, at.getZ() & 15));
            if (drawn != null && kept(drawn)) return true;
        }
        return false;
    }

    private static boolean kept(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("sign");
    }

    private boolean room(WorldGenLevel level, BlockPos foot) {
        BlockState under = level.getBlockState(foot.below());
        if (!under.isFaceSturdy(level, foot.below(), Direction.UP) || !level.getFluidState(foot).isEmpty()) return false;
        int top = high + head.cells().size() + 1;
        for (int y = 0; y <= top; y++) {
            BlockState state = level.getBlockState(foot.above(y));
            // What the dressing strews about may have come before it or not, as the chunks were made: it does not count.
            if (!state.isAir() && !state.canBeReplaced()) return false;
            if (y >= HEAD_ROOM) for (BlockPos by : BlockPos.betweenClosed(foot.offset(-1, y, -1), foot.offset(1, y, 1))) if (!level.getBlockState(by).getCollisionShape(level, by).isEmpty()) return false;
        }
        return true;
    }
}
