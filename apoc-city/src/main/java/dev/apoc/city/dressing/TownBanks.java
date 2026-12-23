package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.city.lost.Lot;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcjty.lostcities.worldgen.IDimensionInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.neoforged.neoforge.common.Tags;

/**
 * The land next to a town, which The Lost Cities raises and lowers to the height of its streets, after the grass was
 * laid: the bed of a river comes up as bare earth, and a hill is cut off as a cliff. The earth gets its grass back, and
 * where it drops by more than a man's height it is held by a wall. What is still bare is mostly grown over. In the town,
 * all of the drop from one level to another is walled. The green of the land is a brighter one than the town's: near a
 * town, and in what it leaves open, the ground is of the town's turf and soil, and goes over into the land in patches.
 */
public final class TownBanks extends Feature<TownBanks.Banks> {
    /**
     * @param wall  what holds a drop
     * @param cover what grows on walls and slopes
     * @param turf  the ground near a town, instead of grass
     * @param soil  what is under it, and shows in patches
     * @param grown what grows on that; none of the land's own plants do
     */
    public record Banks(BlockState wall, Growth cover, BlockState turf, BlockState soil, Rule grown) implements FeatureConfiguration {
        static final Codec<Banks> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("wall").forGetter(Banks::wall),
                Growth.CODEC.fieldOf("cover").forGetter(Banks::cover),
                BlockState.CODEC.fieldOf("turf").forGetter(Banks::turf),
                BlockState.CODEC.fieldOf("soil").forGetter(Banks::soil),
                Rule.CODEC.fieldOf("grown").forGetter(Banks::grown)
        ).apply(i, Banks::new));
    }

    /**
     * How far from town land the ground is looked after, in chunks; how near it drops are walled; how high one is at least
     * and at most; and from how high a drop is grown over.
     */
    private static final int NEAR = 3, WALLED = 1, LEAST = 3, MOST = 24, GROWN = 2;
    /** How far apart the thickest of what grows is, in blocks; how much of the ground has it; and how much is grown over elsewhere. */
    private static final int PATCH = 8;
    private static final float THICK = 0.8f, THIN = 0.3f;
    /** How far from a town all of the ground is the town's, and how far some of it, in blocks; and how wide the patches are. */
    private static final int OURS = 8, THEIRS = 40, BLEND = 9;
    private static final Set<Heightmap.Types> HEIGHTS = EnumSet.allOf(Heightmap.Types.class);

    public TownBanks() {
        super(Banks.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Banks> context) {
        WorldGenLevel level = context.level();
        ChunkPos here = new ChunkPos(context.origin());
        IDimensionInfo of = Lot.info(level);
        if (of == null) return false;
        Map<ChunkPos, Boolean> towns = new HashMap<>(), done = new HashMap<>();
        if (!near(of, towns, here, NEAR + 1)) return false;
        // The Lost Cities raises the heights the game keeps of a chunk but never lowers them: where it has cut a hill away
        // they are of the hill, for us as for the grass and the trees still to come.
        Heightmap.primeHeightmaps(level.getChunk(here.x, here.z), HEIGHTS);
        boolean any = town(of, towns, here) && hold(level, of, context.config().wall, here);
        List<ChunkPos> its = ChunkPos.rangeClosed(here, NEAR + 1).filter(c -> town(of, towns, c)).toList();
        // A drop at a chunk's edge is seen to by whichever of the two is made last, as in TownDressing.
        for (int x = here.getMinBlockX() - 1; x <= here.getMaxBlockX() + 1; x++) for (int z = here.getMinBlockZ() - 1; z <= here.getMaxBlockZ() + 1; z++) {
            ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
            if (town(of, towns, chunk) || !near(of, towns, chunk, NEAR) || !made(level, done, here, chunk)) continue;
            int top = top(level, x, z);
            BlockPos ground = new BlockPos(x, top, z);
            if (level.getBlockState(ground).is(Blocks.DIRT) && level.getBlockState(ground.above()).isAir()) any |= level.setBlock(ground, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            int lowest = top;
            Map<Direction, Integer> below = new EnumMap<>(Direction.class);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int nx = x + side.getStepX(), nz = z + side.getStepZ();
                if (!made(level, done, here, new ChunkPos(nx >> 4, nz >> 4))) continue;
                below.put(side, top(level, nx, nz));
                lowest = Math.min(lowest, below.get(side));
            }
            if (top - lowest >= LEAST && near(of, towns, chunk, WALLED)) for (int y = top - 1; y > Math.max(lowest, top - MOST); y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (earth(level.getBlockState(pos))) any |= level.setBlock(pos, context.config().wall, Block.UPDATE_CLIENTS);
            }
            any |= fade(level, context.config(), ground, lowest, 1 - (away(its, x, z) - OURS) / (THEIRS - OURS));
            for (Map.Entry<Direction, Integer> side : below.entrySet()) if (top - side.getValue() >= GROWN) any |= cover(level, context.config(), ground, side.getKey(), side.getValue());
        }
        return any;
    }

    /**
     * The Lost Cities walls the drop between two levels of a town for a few blocks only, from under the upper one: further
     * down the hill would show, and on top the ground of a yard. That has a kerb at the edge of the town as well.
     */
    private static boolean hold(WorldGenLevel level, IDimensionInfo of, BlockState wall, ChunkPos here) {
        Lot lot = Lot.of(level, of, here);
        if (!lot.town()) return false;
        boolean any = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Lot next = Lot.of(level, of, new ChunkPos(here.x + side.getStepX(), here.z + side.getStepZ()));
            if (next.town() && next.ground() >= lot.ground()) continue;
            for (int i = 0; i < 16; i++) for (int y = next.town() ? next.ground() + 1 : lot.ground(); y <= lot.ground(); y++) {
                BlockPos at = here.getBlockAt(side.getStepX() == 0 ? i : side.getStepX() > 0 ? 15 : 0, y, side.getStepZ() == 0 ? i : side.getStepZ() > 0 ? 15 : 0);
                BlockState state = level.getBlockState(at);
                if (earth(state) || y == lot.ground() && !lot.road() && state.isCollisionShapeFullBlock(level, at) && !level.getBlockState(at.above()).isSolid()) any |= level.setBlock(at, wall, Block.UPDATE_CLIENTS);
            }
        }
        return any;
    }

    /** How far it is to the nearest of {@code chunks}. */
    private static float away(List<ChunkPos> chunks, int x, int z) {
        double least = Double.MAX_VALUE;
        for (ChunkPos c : chunks) least = Math.min(least, Math.hypot(Math.max(0, Math.max(c.getMinBlockX() - x, x - c.getMaxBlockX())), Math.max(0, Math.max(c.getMinBlockZ() - z, z - c.getMaxBlockZ()))));
        return (float) least;
    }

    /** Makes a column of the land one of the town's, down to where its side ends, and lets something grow on it; {@code ours}: how much of the ground there is. */
    private static boolean fade(WorldGenLevel level, Banks banks, BlockPos ground, int lowest, float ours) {
        long seed = level.getSeed(), dice = Patches.dice(seed, ground.getX(), 3, ground.getZ());
        if (!land(level.getBlockState(ground)) || !level.getFluidState(ground.above()).isEmpty()) return false;
        if (ours < 1 && Patches.across(seed ^ BLEND, ground.getX(), ground.getZ(), BLEND, ours) <= 0 && Patches.roll(dice, 0) >= ours * ours) return false;
        boolean bare = Patches.across(seed ^ PATCH, ground.getX(), ground.getZ(), PATCH, 0.4f) > 0.2f;
        // The next chunk's grass and flowers may be here already.
        for (int up = 2; up > 0; up--) if (level.getBlockState(ground.above(up)).getBlock() instanceof BushBlock) level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(ground, bare ? banks.soil : banks.turf, Block.UPDATE_CLIENTS);
        for (int y = ground.getY() - 1; y > Math.max(lowest, ground.getY() - MOST); y--) if (land(level.getBlockState(ground.atY(y)))) level.setBlock(ground.atY(y), banks.soil, Block.UPDATE_CLIENTS);
        float thick = Patches.across(seed, ground.getX(), ground.getZ(), banks.grown.patch(), banks.grown.chance(null, false));
        if (thick > 0 && Patches.roll(dice, 1) < banks.grown.fill() * (0.35f + 0.65f * thick)) banks.grown.pick(dice >>> 48).ifPresent(t -> t.place(level, ground.above(), null, dice));
        return true;
    }

    private static boolean land(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.PODZOL) || state.is(Blocks.GRAVEL);
    }

    /** Lets something grow on one side of a column, down to the ground there. */
    private static boolean cover(WorldGenLevel level, Banks banks, BlockPos top, Direction side, int low) {
        boolean any = false, thick = Patches.across(level.getSeed(), top.getX(), top.getZ(), PATCH, THICK) > 0;
        for (int y = top.getY(); y > Math.max(low, top.getY() - MOST); y--) {
            BlockPos on = top.atY(y), at = on.relative(side);
            long dice = Patches.dice(level.getSeed(), at.getX(), 16 * y + side.get2DDataValue(), at.getZ());
            if (!thick && Patches.roll(dice, 0) >= THIN) continue;
            if (level.getBlockState(on).is(banks.wall.getBlock()) || earth(level.getBlockState(on))) any |= banks.cover.place(level, at, side.getOpposite(), dice);
        }
        return any;
    }

    private static boolean near(IDimensionInfo of, Map<ChunkPos, Boolean> towns, ChunkPos chunk, int chunks) {
        return ChunkPos.rangeClosed(chunk, chunks).anyMatch(c -> town(of, towns, c));
    }

    private static boolean town(IDimensionInfo of, Map<ChunkPos, Boolean> towns, ChunkPos chunk) {
        return towns.computeIfAbsent(chunk, c -> Lot.town(of, c));
    }

    private static boolean made(WorldGenLevel level, Map<ChunkPos, Boolean> done, ChunkPos here, ChunkPos chunk) {
        return chunk.equals(here) || done.computeIfAbsent(chunk, c -> !(level instanceof WorldGenRegion region) || Lot.done(region, c));
    }

    /** The highest block of the ground, be it under water. */
    private static int top(WorldGenLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
    }

    private static boolean earth(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)
                || state.is(Blocks.SANDSTONE) || state.is(BlockTags.TERRACOTTA) || state.is(Tags.Blocks.ORES);
    }
}
