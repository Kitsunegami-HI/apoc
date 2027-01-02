package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Lot;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mcjty.lostcities.worldgen.IDimensionInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * The land next to a town, which The Lost Cities raises and lowers to the height of its streets, after the grass was
 * laid: the bed of a river comes up as bare earth, and a hill is cut off as a cliff. The earth gets its grass back (where
 * another mod has laid ground of its own, as apoc-land does, there is none left), and
 * where it drops by more than a man's height it is held by a wall. What is still bare is mostly grown over. In the town,
 * all of the drop from one level to another is walled. The green of the land is a brighter one than the town's: near a
 * town, and in what it leaves open, the ground is of the town's turf and soil, and goes over into the land in patches,
 * with a tree gone wild here and there. A quay by the sea has a bank of rubble before it in places. From the streets that
 * end there {@link Ways} lead on.
 */
public final class TownBanks extends Feature<TownBanks.Banks> {
    /**
     * @param wall  what holds a drop
     * @param cover what grows on walls and slopes
     * @param turf  the ground near a town, instead of grass
     * @param soil  what is under it, and shows in patches
     * @param grown what grows on that; none of the land's own plants do
     * @param scrub the trees among it
     * @param shore what lies in the water before a quay
     * @param ways  the ways out of the streets
     * @param snow  what is otherwise where the land is under snow
     */
    public record Banks(BlockState wall, Growth cover, BlockState turf, BlockState soil, Rule grown, Scrub scrub, Shore shore, Ways ways, Optional<White> snow) implements FeatureConfiguration {
        static final Codec<Banks> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("wall").forGetter(Banks::wall),
                Growth.CODEC.fieldOf("cover").forGetter(Banks::cover),
                BlockState.CODEC.fieldOf("turf").forGetter(Banks::turf),
                BlockState.CODEC.fieldOf("soil").forGetter(Banks::soil),
                Rule.CODEC.fieldOf("grown").forGetter(Banks::grown),
                Scrub.CODEC.fieldOf("scrub").forGetter(Banks::scrub),
                Shore.CODEC.fieldOf("shore").forGetter(Banks::shore),
                Ways.CODEC.fieldOf("ways").forGetter(Banks::ways),
                White.CODEC.optionalFieldOf("snow").forGetter(Banks::snow)
        ).apply(i, Banks::new));
    }

    /**
     * In the snow nothing covers a wall.
     *
     * @param in     the land
     * @param ground instead of turf and soil
     * @param grown  what comes through it
     * @param leaves the crowns of the trees
     */
    public record White(TagKey<Biome> in, BlockState ground, Rule grown, BlockState leaves) {
        static final Codec<White> CODEC = RecordCodecBuilder.create(i -> i.group(
                TagKey.hashedCodec(Registries.BIOME).fieldOf("in").forGetter(White::in),
                BlockState.CODEC.fieldOf("ground").forGetter(White::ground),
                Rule.CODEC.fieldOf("grown").forGetter(White::grown),
                BlockState.CODEC.fieldOf("leaves").forGetter(White::leaves)
        ).apply(i, White::new));
    }

    /**
     * @param bed    what a bank in the water is of
     * @param on     what lies on it
     * @param chance how likely it is that there is one, in each stretch of {@code patch} blocks of the shore
     */
    public record Shore(BlockState bed, List<Growth> on, float chance, int patch) {
        static final Codec<Shore> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("bed").forGetter(Shore::bed),
                Growth.CODEC.listOf().fieldOf("on").forGetter(Shore::on),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Shore::chance),
                Codec.intRange(1, 32).fieldOf("patch").forGetter(Shore::patch)
        ).apply(i, Shore::new));
    }

    /**
     * How far from town land the ground is looked after, in chunks; how near it drops are walled; how high one is at least
     * and at most; and from how high a drop is grown over.
     */
    private static final int NEAR = 6, WALLED = 1, LEAST = 3, MOST = 24, GROWN = 2;
    /** How far apart the thickest of what grows is, in blocks; how much of the ground has it; and how much is grown over elsewhere. */
    private static final int PATCH = 8;
    private static final float THICK = 0.8f, THIN = 0.3f;
    /** How far from a town all of the ground is the town's, and how far some of it, in blocks; and how wide the patches are. */
    private static final int OURS = 8, THEIRS = 96, BLEND = 9;
    /** How far out from a quay there may be rubble, and how deep the water is there at most. */
    private static final int OFF = 4, DEEP = 12;
    /** The ground round a town that is made the town's, fading out into it; and what is bare earth or rock where it drops. */
    private static final TagKey<Block> LAND = TagKey.create(Registries.BLOCK, ApocCity.id("land")), EARTH = TagKey.create(Registries.BLOCK, ApocCity.id("earth"));
    private static final Set<Heightmap.Types> HEIGHTS = EnumSet.allOf(Heightmap.Types.class);
    /** What is built after this, on the land as it is or with a hill cut back for it: nothing grows there, and no tree near it. */
    private static final TagKey<Structure> KEPT_CLEAR = TagKey.create(Registries.STRUCTURE, ApocCity.id("kept_clear"));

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
        boolean any = town(of, towns, here) ? hold(level, of, context.config().wall, here) | mow(level, of, here) : near(of, towns, here, 1) && context.config().ways.lay(level, of, here);
        if (any) Heightmap.primeHeightmaps(level.getChunk(here.x, here.z), HEIGHTS);
        List<BlockPos> trees = new ArrayList<>();
        Map<ChunkPos, Boolean> land = new HashMap<>();
        List<ChunkPos> its = ChunkPos.rangeClosed(here, NEAR + 1).filter(c -> town(of, towns, c)).toList();
        List<BoundingBox> clear = clear(level, here);
        // A drop at a chunk's edge is seen to by whichever of the two is made last, as in TownDressing.
        for (int x = here.getMinBlockX() - 1; x <= here.getMaxBlockX() + 1; x++) for (int z = here.getMinBlockZ() - 1; z <= here.getMaxBlockZ() + 1; z++) {
            ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
            if (!land.computeIfAbsent(chunk, c -> !town(of, towns, c) && near(of, towns, c, NEAR) && made(level, done, here, c))) continue;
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
                if (level.getBlockState(pos).is(EARTH)) any |= level.setBlock(pos, context.config().wall, Block.UPDATE_CLIENTS);
            }
            float away = away(its, x, z);
            if (away <= OFF) any |= shore(level, context.config().shore, ground, here);
            boolean kept = within(clear, x, z, 0);
            Optional<White> snow = context.config().snow.filter(s -> level.getBiome(ground).is(s.in));
            if (fade(level, context.config(), snow, ground, lowest, 1 - (away - OURS) / (THEIRS - OURS), !kept)) {
                any = true;
                if (context.config().scrub.here(level, ground, here) && away > Scrub.REACH && !within(clear, x, z, Scrub.REACH)) trees.add(ground.above());
            }
            if (!kept && snow.isEmpty()) for (Map.Entry<Direction, Integer> side : below.entrySet()) if (top - side.getValue() >= GROWN) any |= cover(level, context.config(), ground, side.getKey(), side.getValue());
        }
        for (BlockPos tree : trees) context.config().scrub.grow(level, tree, context.config().snow.filter(s -> level.getBiome(tree).is(s.in)).map(White::leaves));
        return any;
    }

    /** Rubble before a quay: a bank of it in the water, to its surface where something is to lie on it. */
    private static boolean shore(WorldGenLevel level, Shore shore, BlockPos bed, ChunkPos here) {
        if (level.getFluidState(bed.above()).isEmpty()) return false;
        int water = level.getHeight(Heightmap.Types.WORLD_SURFACE, bed.getX(), bed.getZ()) - 1;
        if (water - bed.getY() > DEEP || Patches.across(level.getSeed() ^ OFF, bed.getX(), bed.getZ(), shore.patch, shore.chance) <= 0) return false;
        // What lies on it takes two blocks each way: they are laid out by twos, and each two is of one chunk.
        BlockPos two = new BlockPos(bed.getX() & ~1, 0, bed.getZ() & ~1);
        long dice = Patches.dice(level.getSeed(), two.getX(), 30, two.getZ()), own = Patches.dice(level.getSeed(), bed.getX(), 31, bed.getZ());
        boolean carries = Patches.roll(dice, 0) < 0.6f && new ChunkPos(two).equals(here);
        for (int y = bed.getY() + 1; y <= water - (carries ? 0 : (int) (3 * Patches.roll(own, 0))); y++) level.setBlock(bed.atY(y), shore.bed, Block.UPDATE_CLIENTS);
        if (carries && (bed.getX() & 1) == 1 && (bed.getZ() & 1) == 1 && !shore.on.isEmpty() && BlockPos.betweenClosedStream(two.atY(water), two.offset(1, water, 1)).allMatch(p -> level.getBlockState(p).is(shore.bed.getBlock())))
            shore.on.get((int) Math.floorMod(dice >>> 40, (long) shore.on.size())).place(level, two.atY(water + 1), null, dice >>> 24);
        return true;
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
                if (state.is(EARTH) || y == lot.ground() && state.isCollisionShapeFullBlock(level, at) && (!lot.road() || state.is(BlockTags.MINEABLE_WITH_SHOVEL))) any |= level.setBlock(at, wall, Block.UPDATE_CLIENTS);
            }
        }
        return any;
    }

    /**
     * Where a hill was one block higher than the ground of an open lot, The Lost Cities leaves the top of it: it would lie
     * on the yard and its paths as a mat of bright grass.
     */
    private static boolean mow(WorldGenLevel level, IDimensionInfo of, ChunkPos here) {
        Lot lot = Lot.of(level, of, here);
        if (!lot.town() || lot.building() || lot.road()) return false;
        boolean any = false;
        for (BlockPos at : BlockPos.betweenClosed(here.getBlockAt(0, lot.ground() + 1, 0), here.getBlockAt(15, lot.ground() + 1, 15))) {
            BlockState state = level.getBlockState(at);
            if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM)) any |= level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return any;
    }

    /** How far it is to the nearest of {@code chunks}. */
    private static float away(List<ChunkPos> chunks, int x, int z) {
        double least = Double.MAX_VALUE;
        for (ChunkPos c : chunks) least = Math.min(least, Math.hypot(Math.max(0, Math.max(c.getMinBlockX() - x, x - c.getMaxBlockX())), Math.max(0, Math.max(c.getMinBlockZ() - z, z - c.getMaxBlockZ()))));
        return (float) least;
    }

    /** Makes a column of the land one of the town's, down to where its side ends, and lets something grow on it if it {@code grows}; {@code ours}: how much of the ground there is. */
    private static boolean fade(WorldGenLevel level, Banks banks, Optional<White> snow, BlockPos ground, int lowest, float ours, boolean grows) {
        long seed = level.getSeed(), dice = Patches.dice(seed, ground.getX(), 3, ground.getZ());
        if (!level.getBlockState(ground).is(LAND) || !level.getFluidState(ground.above()).isEmpty()) return false;
        if (ours < 1 && Patches.across(seed ^ BLEND, ground.getX(), ground.getZ(), BLEND, ours) <= 0 && Patches.roll(dice, 0) >= ours * ours) return false;
        boolean bare = Patches.across(seed ^ PATCH, ground.getX(), ground.getZ(), PATCH, 0.4f) > 0.2f;
        // The next chunk's grass and flowers may be here already.
        for (int up = 2; up > 0; up--) if (level.getBlockState(ground.above(up)).getBlock() instanceof BushBlock) level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockState turf = snow.map(White::ground).orElse(banks.turf), soil = snow.map(White::ground).orElse(banks.soil);
        Rule grown = snow.map(White::grown).orElse(banks.grown);
        level.setBlock(ground, bare ? soil : turf, Block.UPDATE_CLIENTS);
        for (int y = ground.getY() - 1; y > Math.max(lowest, ground.getY() - MOST); y--) if (level.getBlockState(ground.atY(y)).is(LAND)) level.setBlock(ground.atY(y), soil, Block.UPDATE_CLIENTS);
        float thick = Patches.across(seed, ground.getX(), ground.getZ(), grown.patch(), grown.chance(null, false));
        if (grows && thick > 0 && Patches.roll(dice, 1) < Math.min(1, 0.4f + ours) * grown.fill() * (0.35f + 0.65f * thick)) grown.pick(dice >>> 48).ifPresent(t -> t.place(level, ground.above(), null, dice));
        return true;
    }

    /** Where such a structure has a piece in this chunk or one beside it, and the land round that which it shapes. */
    private static List<BoundingBox> clear(WorldGenLevel level, ChunkPos here) {
        List<BoundingBox> all = new ArrayList<>();
        if (!(level instanceof WorldGenRegion region)) return all;
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ChunkPos.rangeClosed(here, 1).filter(c -> region.hasChunk(c.x, c.z)).forEach(c -> region.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences().forEach((structure, starts) -> {
            if (structures.wrapAsHolder(structure).is(KEPT_CLEAR)) for (long from : starts) {
                ChunkPos at = new ChunkPos(from);
                StructureStart start = region.hasChunk(at.x, at.z) ? region.getChunk(at.x, at.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure) : null;
                if (start == null || !start.isValid()) continue;
                // Round its pieces too, as far as it says it shapes the land: a hill it cuts back there would leave what grew on it in the air.
                int round = Math.max(0, BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow().minX() - start.getBoundingBox().minX());
                start.getPieces().stream().map(piece -> piece.getBoundingBox().inflatedBy(round)).filter(box -> !all.contains(box)).forEach(all::add);
            }
        }));
        return all;
    }

    private static boolean within(List<BoundingBox> boxes, int x, int z, int by) {
        return boxes.stream().anyMatch(b -> x >= b.minX() - by && x <= b.maxX() + by && z >= b.minZ() - by && z <= b.maxZ() + by);
    }

    /** Lets something grow on one side of a column, down to the ground there. */
    private static boolean cover(WorldGenLevel level, Banks banks, BlockPos top, Direction side, int low) {
        boolean any = false, thick = Patches.across(level.getSeed(), top.getX(), top.getZ(), PATCH, THICK) > 0;
        for (int y = top.getY(); y > Math.max(low, top.getY() - MOST); y--) {
            BlockPos on = top.atY(y), at = on.relative(side);
            long dice = Patches.dice(level.getSeed(), at.getX(), 16 * y + side.get2DDataValue(), at.getZ());
            if (!thick && Patches.roll(dice, 0) >= THIN) continue;
            if (level.getBlockState(on).is(banks.wall.getBlock()) || level.getBlockState(on).is(EARTH)) any |= banks.cover.place(level, at, side.getOpposite(), dice);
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

    /** The highest block of the ground, be it under water, or under a tree that the next chunk has already. */
    static int top(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
        for (BlockState state = level.getBlockState(at); at.getY() > level.getMinBuildHeight() && (!state.blocksMotion() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)); state = level.getBlockState(at)) at.move(Direction.DOWN);
        return at.getY();
    }
}
