package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * A length of rope in the air, as a piece of a structure: it runs straight along one axis, block by block, and may hang down
 * at its end, where it is torn. Its heights are told at the borders between two blocks, in eighths, and each block of
 * {@code apoc_facility:steel_cable} goes from the one to the other: so it never breaks off. It goes only where there is air.
 */
public final class Rope extends StructurePiece {
    private static final ResourceLocation CABLE = ResourceLocation.fromNamespaceAndPath("apoc_facility", "steel_cable");
    /** What a block has of it: eighths of its height; and the {@code rise} that is none, but straight down. */
    static final int EIGHTHS = 8, HANGS = 9;
    /** How many blocks one piece is long: a tree keeps off the whole box of each. */
    private static final int LENGTH = 16;
    /** How a torn one leaves its clamp, stiff at first, for none to three blocks: then it is at the floor of a cell, and hangs. */
    private static final int[][] TORN = {{0}, {0, -8}, {0, -2, -8}, {0, -3, -8, -16}};

    /**
     * One block of it.
     *
     * @param height how high its lower end is over the floor of its cell
     * @param rise   how much higher the end is towards {@code facing}
     */
    record Length(BlockPos at, int height, int rise, Direction facing) {}

    private final BlockPos from;
    private final Direction way;
    private final int[] heights;
    private final int down;

    /**
     * @param from    its first cell; it comes in at the floor of that, from behind
     * @param way     where it goes from there
     * @param heights how high it is at each border between two cells, over the floor of the first: one more than it is long
     * @param down    by so much it hangs straight down from its end, which then is at the floor of a cell; 0: it does not
     */
    public Rope(BlockPos from, Direction way, int[] heights, int down) {
        super(ApocLand.ROPE.get(), 0, box(lengths(from, way, heights, down)));
        this.from = from;
        this.way = way;
        this.heights = heights;
        this.down = down;
    }

    public Rope(CompoundTag tag) {
        super(ApocLand.ROPE.get(), tag);
        from = BlockPos.of(tag.getLong("From"));
        way = Direction.from2DDataValue(tag.getInt("Way"));
        heights = tag.getIntArray("Heights");
        down = tag.getInt("Down");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putLong("From", from.asLong());
        tag.putInt("Way", way.get2DDataValue());
        tag.putIntArray("Heights", heights);
        tag.putInt("Down", down);
    }

    /** One that hangs between two ends {@code cells} apart, the far one {@code rise} blocks higher; none if it would be steeper than a block shows. */
    static List<Rope> hung(BlockPos from, Direction way, int cells, int rise, double sag) {
        int[] all = curve(cells, rise, sag);
        return all == null ? List.of() : along(from, way, all);
    }

    /** One of those heights, in pieces. */
    static List<Rope> along(BlockPos from, Direction way, int[] heights) {
        List<Rope> ropes = new ArrayList<>();
        for (int i = 0; i < heights.length - 1; i += LENGTH) ropes.add(new Rope(from.relative(way, i), way, Arrays.copyOfRange(heights, i, Math.min(i + LENGTH + 1, heights.length)), 0));
        return ropes;
    }

    /** One that is torn: it goes on for {@code out} blocks and hangs from there, {@code down} eighths long. */
    static Rope torn(BlockPos from, Direction way, int out, int down) {
        return new Rope(from, way, TORN[out], down);
    }

    /**
     * How a rope hangs between two points {@code cells} apart, the second {@code rise} higher, in eighths at each border: a
     * chain's curve, which between two ends of one height would be {@code sag} deep. Null if it is steeper than one in one somewhere.
     */
    static int[] curve(int cells, int rise, double sag) {
        double half = cells / 2.0, slack = 0, most = 4;
        // The chain's own measure of how tight it is: (cosh u - 1) / u = sag / half.
        for (int i = 0; i < 40; i++) {
            double u = (slack + most) / 2;
            if ((Math.cosh(u) - 1) / u < sag / half) slack = u;
            else most = u;
        }
        double wide = half / most, lean = rise / (2 * wide * Math.sinh(most)), low = half - wide * Math.log(lean + Math.sqrt(lean * lean + 1));
        int[] all = new int[cells + 1];
        for (int i = 0; i <= cells; i++) {
            double y = sag <= 0 ? (double) rise * i / cells : wide * (Math.cosh((i - low) / wide) - Math.cosh(low / wide));
            all[i] = (int) Math.round(EIGHTHS * y);
            if (i > 0 && Math.abs(all[i] - all[i - 1]) > EIGHTHS) return null;
        }
        return all;
    }

    List<Length> lengths() {
        return lengths(from, way, heights, down);
    }

    /** What it is of, block by block. */
    static List<Length> lengths(BlockPos from, Direction way, int[] heights, int down) {
        List<Length> all = new ArrayList<>();
        for (int i = 0; i + 1 < heights.length; i++) {
            int a = heights[i], b = heights[i + 1], low = Math.min(a, b);
            all.add(new Length(from.relative(way, i).above(Math.floorDiv(low, EIGHTHS)), Math.floorMod(low, EIGHTHS), Math.abs(a - b), b >= a ? way : way.getOpposite()));
        }
        // It hangs at the border of the next cell on, from its top.
        BlockPos end = from.relative(way, heights.length - 1).above(Math.floorDiv(heights[heights.length - 1], EIGHTHS));
        for (int left = down; left > 0; left -= EIGHTHS) all.add(new Length(end = end.below(), Math.max(0, EIGHTHS - left), HANGS, way.getOpposite()));
        return all;
    }

    private static BoundingBox box(List<Length> of) {
        return BoundingBox.encapsulatingPositions(of.stream().map(Length::at).toList()).orElseThrow();
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, BlockPos pivot) {
        Block cable = BuiltInRegistries.BLOCK.getOptional(CABLE).orElse(null);
        if (cable == null) return;
        for (Length l : lengths()) {
            if (!chunk.isInside(l.at)) continue;
            if (level.isEmptyBlock(l.at)) level.setBlock(l.at, with(with(cable.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, l.facing), "height", l.height), "rise", l.rise), Block.UPDATE_CLIENTS);
            // What hangs down ends on whatever is there.
            else if (l.rise == HANGS) return;
        }
    }

    /** {@code state} with that property, by its name: a block of apoc-facility's is known here by its id alone. */
    @SuppressWarnings("unchecked")
    static <T extends Comparable<T>> BlockState with(BlockState state, String name, T value) {
        Property<T> property = (Property<T>) state.getBlock().getStateDefinition().getProperty(name);
        return property == null || !property.getPossibleValues().contains(value) ? state : state.setValue(property, value);
    }
}
