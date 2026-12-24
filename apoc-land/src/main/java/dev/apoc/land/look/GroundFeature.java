package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.TownQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Lays the ground of a chunk's land: earth, grass and sand of the game's become what the look of the land there has. Before
 * anything is built on it, so that buildings stand on this ground; not in towns, which have their own, nor under water.
 */
public final class GroundFeature extends Feature<NoneFeatureConfiguration> {
    /** What of the game's own is replaced. */
    public static final TagKey<Block> EARTH = TagKey.create(Registries.BLOCK, ApocLand.id("earth"));
    /** How far down a slope or a cliff what shows is seen to. */
    private static final int MOST = 128;

    public GroundFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        if (TownQuery.get().isTown(level.getLevel(), chunk)) return false;
        Look.Here here = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            int top = top(level, x, z);
            BlockState on = level.getBlockState(at.set(x, top, z));
            // Bare dirt is a lump the next chunk has put into the rock here, if that was made before: it is seen to in the end, as those that come later are.
            if (!on.is(EARTH) || on.is(Blocks.DIRT) || !level.getFluidState(at.set(x, top + 1, z)).isEmpty()) continue;
            Look look = here.at(x, top, z);
            if (look == null) continue;
            Look.Ground ground = look.ground();
            lay(level, ground, at, x, top, z, Math.min(top - ground.depth(), Math.min(Math.min(top(level, x + 1, z), top(level, x - 1, z)), Math.min(top(level, x, z + 1), top(level, x, z - 1)))));
            any = true;
        }
        return any;
    }

    /** Makes a column of the game's earth, from {@code top} down to {@code lowest}, one of this ground. */
    public static void lay(WorldGenLevel level, Look.Ground ground, BlockPos.MutableBlockPos at, int x, int top, int z, int lowest) {
        level.setBlock(at.set(x, top, z), top(ground, level.getSeed(), x, z), Block.UPDATE_CLIENTS);
        for (int y = top - 1; y >= Math.max(lowest, top - MOST); y--) if (level.getBlockState(at.set(x, y, z)).is(EARTH)) level.setBlock(at, ground.under(), Block.UPDATE_CLIENTS);
    }

    /** How far it is to the middle of the nearest of these paths, about. */
    public static float path(Look.Paths paths, long seed, int x, int z) {
        return Patches.path(seed + 97, x, z, paths.apart());
    }

    private static BlockState top(Look.Ground ground, long seed, int x, int z) {
        if (ground.paths().isPresent()) {
            Look.Paths p = ground.paths().get();
            // Trodden bare in the middle, half grown over at its sides.
            if (path(p, seed, x, z) < p.wide() * (0.35f + 0.3f * Patches.roll(Patches.dice(seed + 98, x, 9, z), 0))) return p.block();
        }
        for (int i = 0; i < ground.patches().size(); i++) {
            Look.Patch p = ground.patches().get(i);
            float thick = Patches.across(seed + 101 + i, x, z, p.patch(), p.chance());
            // Whole in the middle, crumbling at the edge.
            if (thick > 0 && Patches.roll(Patches.dice(seed + i, x, 9, z), 0) < thick * 3) return p.block();
        }
        return ground.top();
    }

    /** The highest block of the ground, be it under water. Where a hill was cut off since, as for a town next to it, the height the game keeps is still the hill's. */
    public static int top(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
        while (at.getY() > level.getMinBuildHeight() && !level.getBlockState(at).blocksMotion()) at.move(Direction.DOWN);
        return at.getY();
    }
}
