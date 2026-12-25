package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.TownQuery;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
    /** How far down a slope or a cliff what shows is seen to; and how deep the game's own soil goes, which shows where a hollow cuts in under the top. */
    private static final int MOST = 128, SOIL = 6;
    /** It is steep where the land falls three blocks from three on this side to three on the other. */
    private static final int ASIDE = 3, FALL = 3;

    public GroundFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        if (TownQuery.get().isTown(level.getLevel(), chunk)) return false;
        Look.Here here = new Look.Here(level);
        Built built = new Built(level, chunk);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            int top = top(level, x, z);
            // Powder snow holds nothing up, so what is under it is told as the top.
            while (level.getBlockState(at.set(x, top + 1, z)).is(Blocks.POWDER_SNOW)) top++;
            BlockState on = level.getBlockState(at.set(x, top, z));
            if (on.is(BlockTags.BASE_STONE_OVERWORLD)) {
                rock(level, here, at, x, top, z);
                continue;
            }
            // Bare dirt is a lump the next chunk has put into the rock here, if that was made before: it is seen to in the end, as those that come later are.
            if (!on.is(EARTH) || on.is(Blocks.DIRT) || !level.getFluidState(at.set(x, top + 1, z)).isEmpty()) continue;
            Look look = here.at(x, top, z);
            if (look == null) continue;
            Look.Ground ground = look.ground();
            lay(level, ground, at, x, top, z, Math.min(top - ground.depth(), Math.min(Math.min(top(level, x + 1, z), top(level, x - 1, z)), Math.min(top(level, x, z + 1), top(level, x, z - 1)))),
                    // Where a building will stand nothing of a steep slope: it keeps in its yard what it finds.
                    !built.holds(at.set(x, top, z)), false);
            any = true;
        }
        return any;
    }

    /** Bare stone of the game's, as far down as it lies open at a side: rock of this land's own, if it has any. */
    private static void rock(WorldGenLevel level, Look.Here here, BlockPos.MutableBlockPos at, int x, int top, int z) {
        if (!level.getFluidState(at.set(x, top + 1, z)).isEmpty()) return;
        Look look = here.at(x, top, z);
        if (look == null || look.ground().rock().isEmpty()) return;
        int lowest = Math.max(top - MOST, Math.min(Math.min(top(level, x + 1, z), top(level, x - 1, z)), Math.min(top(level, x, z + 1), top(level, x, z - 1))));
        for (int y = top; y >= Math.min(top, lowest); y--) if (level.getBlockState(at.set(x, y, z)).is(BlockTags.BASE_STONE_OVERWORLD)) level.setBlock(at, look.ground().rock().get(), Block.UPDATE_CLIENTS);
    }

    /** Makes a column of the game's earth, from {@code top} down to {@code lowest}, one of this ground. */
    public static void lay(WorldGenLevel level, Look.Ground ground, BlockPos.MutableBlockPos at, int x, int top, int z, int lowest) {
        lay(level, ground, at, x, top, z, lowest, true, false);
    }

    /** Likewise where a place has cut the land or heaped it up; {@code edge}: on the edge of a step, which then is a steep one. */
    public static void cut(WorldGenLevel level, Look.Ground ground, BlockPos.MutableBlockPos at, int x, int top, int z, boolean edge) {
        lay(level, ground, at, x, top, z, top - ground.depth(), true, edge);
    }

    /** Likewise in a building's yard: whoever made that level left nothing of a steep slope there. */
    public static void yard(WorldGenLevel level, Look.Ground ground, BlockPos.MutableBlockPos at, int x, int top, int z) {
        lay(level, ground, at, x, top, z, top - ground.depth(), false, false);
    }

    private static void lay(WorldGenLevel level, Look.Ground ground, BlockPos.MutableBlockPos at, int x, int top, int z, int lowest, boolean open, boolean edge) {
        long seed = level.getSeed();
        BlockState on = ground.top(), under = ground.under();
        // A path is trodden bare in the middle, half grown over at its sides.
        Look.Paths path = ground.paths().orElse(null);
        if (path != null && path(path, seed, x, z) < path.wide() * (0.35f + 0.3f * Patches.roll(Patches.dice(seed + 98, x, 9, z), 0)) && (path.worn() == 0 || Patches.waves(seed + 96, x, z, 5) >= path.worn())) on = path.step().filter(s -> open && top + 1 == height(level, x, z)).flatMap(s -> step(level, path, s, x, z)).orElse(path.block());
        else for (int i = 0; i < ground.patches().size(); i++) {
            Look.Patch p = ground.patches().get(i);
            boolean steep = p.where() == Look.Lie.STEEP;
            // Whole in the middle, crumbling at the edge.
            if (Patches.roll(Patches.dice(seed + i, x, 9, z), 0) >= 3 * Patches.across(seed + 101 + i, x, z, p.patch(), p.chance()) || steep && !edge && !(open && steep(level, x, z))) continue;
            on = p.block();
            if (steep) under = on;
            break;
        }
        level.setBlock(at.set(x, top, z), on, Block.UPDATE_CLIENTS);
        int y = top - 1;
        for (; y >= Math.max(lowest, top - MOST); y--) {
            BlockState there = level.getBlockState(at.set(x, y, z));
            if (there.is(EARTH)) level.setBlock(at, under, Block.UPDATE_CLIENTS);
            else if (ground.rock().isPresent() && there.is(BlockTags.BASE_STONE_OVERWORLD)) level.setBlock(at, ground.rock().get(), Block.UPDATE_CLIENTS);
        }
        // And of the game's soil below that what shows in a hollow; the rest nobody sees, and lumps of the next chunk's lie there too.
        for (; open && y >= top - SOIL; y--) if (level.getBlockState(at.set(x, y, z)).is(EARTH) && bare(level, at)) level.setBlock(at.set(x, y, z), under, Block.UPDATE_CLIENTS);
    }

    /** Whether there is air below a block or beside it. */
    private static boolean bare(WorldGenLevel level, BlockPos.MutableBlockPos at) {
        int x = at.getX(), y = at.getY(), z = at.getZ();
        return level.getBlockState(at.set(x, y - 1, z)).isAir() || level.getBlockState(at.set(x + 1, y, z)).isAir() || level.getBlockState(at.set(x - 1, y, z)).isAir()
                || level.getBlockState(at.set(x, y, z + 1)).isAir() || level.getBlockState(at.set(x, y, z - 1)).isAir();
    }

    /** Whether a column stands on the edge of a step where it is steep, by the heights the game keeps from before anything was built: they are the same whichever chunk is first. */
    private static boolean steep(WorldGenLevel level, int x, int z) {
        int y = height(level, x, z);
        return (height(level, x + 1, z) < y || height(level, x - 1, z) < y || height(level, x, z + 1) < y || height(level, x, z - 1) < y)
                && Math.max(Math.abs(height(level, x + ASIDE, z) - height(level, x - ASIDE, z)), Math.abs(height(level, x, z + ASIDE) - height(level, x, z - ASIDE))) >= FALL;
    }

    /** The stair of a path there: where it climbs its upper block is one, up from the side on which the path goes down. */
    private static Optional<BlockState> step(WorldGenLevel level, Look.Paths path, BlockState step, int x, int z) {
        int y = height(level, x, z);
        Direction down = null;
        float best = path.wide() / 2;
        for (Direction way : Direction.Plane.HORIZONTAL) {
            float off = path(path, level.getSeed(), x + way.getStepX(), z + way.getStepZ());
            if (off >= best || height(level, x + way.getStepX(), z + way.getStepZ()) != y - 1 || height(level, x - way.getStepX(), z - way.getStepZ()) < y) continue;
            best = off;
            down = way;
        }
        return down == null ? Optional.empty() : Optional.of(step.setValue(BlockStateProperties.HORIZONTAL_FACING, down.getOpposite()));
    }

    /** One over the highest block of the land from before anything was built. */
    public static int height(WorldGenLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
    }

    /** How far it is to the middle of the nearest of these paths, about. */
    public static float path(Look.Paths paths, long seed, int x, int z) {
        return Patches.path(seed + 97, x, z, paths.apart());
    }

    /** The highest block of the ground, be it under water. Where a hill was cut off since, as for a town next to it, the height the game keeps is still the hill's. */
    public static int top(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
        while (at.getY() > level.getMinBuildHeight() && !level.getBlockState(at).blocksMotion()) at.move(Direction.DOWN);
        return at.getY();
    }
}
