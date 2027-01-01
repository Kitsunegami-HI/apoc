package dev.apoc.facility.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.land.BranchBlock;
import dev.apoc.facility.town.TownBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The land made to meet a building that stands on uneven ground ({@code earthwork} of {@link LevelGroundStructure}). Its
 * ground floor is midway between the lowest and the highest ground under it, so on one side it stands above the land and on
 * the other the land stands above it. Vanilla's {@code beard_thin} only fits the land a few blocks round, and would leave
 * the one side hanging over a drop and the other against a bank of earth as high as the hill.
 *
 * <p>So, chunk by chunk as the building is put down: under it every gap is filled up to its bottom; round it, out to
 * {@link #bank} blocks, the ground is banked up to it or cut back from it, one block of height for each block out. The
 * bank is made of the ground's own blocks (grass over dirt, sand over sandstone, a town's turf over its soil), and can be
 * walked up from every side.
 * Only the land is touched: water, and anything built, are left as they are.
 */
public final class Earthwork {
    /** What is land, and may be dug away or banked up; and what of it is no soil of the game's, and a bank is made of it as it lies. */
    static final TagKey<Block> SHAPED = TagKey.create(Registries.BLOCK, ApocFacility.id("land/shaped")), KEPT = TagKey.create(Registries.BLOCK, ApocFacility.id("land/kept"));
    /** How far round a building vanilla fits the land to it, and so how far the chunks round see it at least. */
    static final int BEARD = 12;
    /** A gap under a building deeper than this is a cave, and is left open. */
    private static final int DEEPEST_FILL = 32;
    /** Below this many blocks the ground is not copied: the bank is made of the deepest one copied. */
    private static final int PROFILE = 4;

    private Earthwork() {}

    /**
     * What a building says with {@code earthwork}: that the land is made to meet it, and its ground floor put midway between
     * the lowest and the highest ground under it. Of the ground looked at under it, up to {@code water} (a share, 0 to 1) may
     * be under water, none of it higher than its ground floor: it is filled, as the gaps under it are. {@code sunk}: how many
     * of its layers lie in the ground, under the one that is level with it: as many as its {@code start_height} is below 0.
     */
    public record Settings(float water, int sunk) {
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 1).optionalFieldOf("water", 0f).forGetter(Settings::water),
                Codec.intRange(0, 16).optionalFieldOf("sunk", 0).forGetter(Settings::sunk)
        ).apply(i, Settings::new));
    }

    /**
     * How far out the land is shaped round a building whose ground may be {@code maxSlope} uneven: it stands at most half
     * that above or below the ground where the ground was looked at; and a few blocks more for the ground between the
     * looks, and just outside.
     */
    public static int bank(int maxSlope) {
        return maxSlope / 2 + 4;
    }

    /**
     * Shapes the land in {@code area} (a chunk being generated) round {@code building}, which fills its box from side to
     * side and whose ground floor is level with {@code ground}: under it every gap is filled up to its bottom, and round it
     * the ground {@code d} blocks out is made no more than {@code d} above or below {@code ground}, out to {@code bank}.
     */
    public static void shape(WorldGenLevel level, BoundingBox building, int ground, int bank, BoundingBox area) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(area.minX(), building.minX() - bank); x <= Math.min(area.maxX(), building.maxX() + bank); x++) {
            for (int z = Math.max(area.minZ(), building.minZ() - bank); z <= Math.min(area.maxZ(), building.maxZ() + bank); z++) {
                int dx = Math.max(0, Math.max(building.minX() - x, x - building.maxX()));
                int dz = Math.max(0, Math.max(building.minZ() - z, z - building.maxZ()));
                if (dx == 0 && dz == 0) {
                    fillUnder(level, at.set(x, building.minY() - 1, z));
                    continue;
                }
                double out = Math.sqrt(dx * dx + dz * dz);
                if (out <= bank) meet(level, at.set(x, 0, z), ground - (int) out, ground + (int) out);
            }
        }
    }

    /** Fills the gap from {@code at}, just under the building, down to the ground; if it is not a cave. */
    private static void fillUnder(WorldGenLevel level, BlockPos.MutableBlockPos at) {
        int bottom = at.getY();
        while (hollow(level.getBlockState(at))) {
            if (bottom - at.getY() >= DEEPEST_FILL || at.getY() <= level.getMinBuildHeight()) return;
            at.move(Direction.DOWN);
        }
        BlockState fill = steady(level.getBlockState(at));
        for (int y = at.getY() + 1; y <= bottom; y++) level.setBlock(at.setY(y), fill, Block.UPDATE_CLIENTS);
    }

    /** Banks the ground of the column at {@code at} up to {@code low}, or cuts it down to {@code high}, if it is land. */
    private static void meet(WorldGenLevel level, BlockPos.MutableBlockPos at, int low, int high) {
        int x = at.getX(), z = at.getZ();
        // The heightmap kept while the world is made, or the one kept after; whichever is higher is the top.
        int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z)) - 1;
        at.setY(top);
        while (at.getY() > level.getMinBuildHeight() && loose(level.getBlockState(at))) at.move(Direction.DOWN);
        BlockState surface = level.getBlockState(at);
        if (!surface.getFluidState().isEmpty() || !surface.is(SHAPED)) return;
        int land = at.getY();
        if (land > high) {
            for (int y = top; y > high; y--) {
                BlockState s = level.getBlockState(at.setY(y));
                if (!loose(s) && !s.is(SHAPED)) break;
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            if (level.getBlockState(at.setY(high)).is(SHAPED)) level.setBlock(at, surface(surface), Block.UPDATE_CLIENTS);
        } else if (land < low) {
            // The ground's own blocks, top down, as they lie here.
            BlockState[] profile = new BlockState[PROFILE];
            profile[0] = surface(surface);
            for (int k = 1; k < PROFILE; k++) {
                BlockState s = level.getBlockState(at.setY(land - k));
                profile[k] = s.getFluidState().isEmpty() && s.is(SHAPED) ? steady(s) : profile[k - 1];
            }
            for (int y = land + 1; y <= low; y++) level.setBlock(at.setY(y), profile[Math.min(low - y, PROFILE - 1)], Block.UPDATE_CLIENTS);
        }
    }

    /** Air, water, or what grows or lies on the ground: what is not the ground itself. */
    private static boolean loose(BlockState s) {
        if (s.isAir()) return true;
        if (!s.getFluidState().isEmpty()) return false;
        return s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.getBlock() instanceof BranchBlock || s.getBlock() instanceof BushBlock
                || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO);
    }

    /** What may be under a building and should not be: air, water, plants. */
    private static boolean hollow(BlockState s) {
        return s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced() || s.getBlock() instanceof BushBlock;
    }

    /** The ground's top block as it lies, or stone if it is no plain ground. */
    private static BlockState surface(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRAVEL) ? s.getBlock().defaultBlockState() : steady(s);
    }

    /**
     * What to build ground of, from a block of it: dirt for grass and the like, soil for a town's turf, sandstone for sand,
     * the same for {@link #KEPT ground of other sorts}, stone and terracotta; stone for anything else, and for ores, which
     * are not to be copied.
     */
    private static BlockState steady(BlockState s) {
        if (s.is(KEPT)) return s.getBlock().defaultBlockState();
        if (s.is(TownBlocks.TOWN_TURF.get())) return TownBlocks.TOWN_SOIL.get().defaultBlockState();
        if (s.is(BlockTags.DIRT)) return Blocks.DIRT.defaultBlockState();
        if (s.is(Blocks.RED_SAND) || s.is(Blocks.RED_SANDSTONE)) return Blocks.RED_SANDSTONE.defaultBlockState();
        if (s.is(BlockTags.SAND) || s.is(Blocks.SANDSTONE)) return Blocks.SANDSTONE.defaultBlockState();
        if (s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PACKED_ICE)
                || s.is(Blocks.CALCITE)) {
            return s.getBlock().defaultBlockState();
        }
        return Blocks.STONE.defaultBlockState();
    }
}
