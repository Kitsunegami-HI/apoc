package dev.apoc.facility.worldgen;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * Vanilla's {@code minecraft:jigsaw} out at sea: afloat, its {@code ground_level} level with the top block of the water, or on
 * the bed. All of it lies over one of its biomes and water as deep as {@code water} says, with nothing but sea for
 * {@code shore} blocks round it. Each of the four ways it can be turned is tried, in the chunk the structure set picked and
 * then in those round it; if none will do, the set tries another of its structures.
 *
 * <p>What it writes beyond its templates goes straight into the world and is no piece of it: legs down to the bed, a skirt of
 * ice ({@link Ice}), the lane it came by ({@link Lane}), and small things round about ({@link Outlying}). Whoever is at a buoy a
 * hundred blocks off is not told that he has come to the rig, and the rig's mark on the chart stays in its middle.
 *
 * <p>The game shows a structure only to the chunks within eight of the one it starts in: all this has to be within 128 blocks
 * of that one's corner, wherever it went from there and however it is turned.
 */
public final class SeaStructure extends Structure {
    /** What stands in its lowest layer is a leg if it is one of these: a whole block, or a post, of one cell. */
    public static final TagKey<Block> LEGS = TagKey.create(Registries.BLOCK, ApocFacility.id("sea/legs"));
    /** The sea is looked at this often, in blocks, on one grid for the whole world: the places tried share most of their looks. The bed goes up and down slowly. */
    private static final int STEP = 16;
    private static final int ATTEMPTS = 24;
    /** So many blocks from the corner of the chunk it starts in, any way, a structure is still seen. */
    private static final int SEEN = 128;
    private static final int SALT = 0x5EA;
    /** The game's small icebergs, which are features, reach this far from where they begin. */
    private static final int SMALL_BERG = 12;
    /** For ragged edges: the same wherever one asks, whichever chunk is made first. */
    private static final SimplexNoise RAGGED = new SimplexNoise(new LegacyRandomSource(SALT));

    public enum Seat implements StringRepresentable {
        SURFACE("surface"), BED("bed");

        private final String id;

        Seat(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    /** How deep the sea may be, in blocks of water, wherever it is looked at. */
    public record Water(int least, int most) {
        static final Codec<Water> CODEC = RecordCodecBuilder.<Water>create(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("least").forGetter(Water::least),
                ExtraCodecs.POSITIVE_INT.fieldOf("most").forGetter(Water::most)
        ).apply(i, Water::new)).validate(w -> w.least <= w.most ? DataResult.success(w) : DataResult.error(() -> "water: least " + w.least + " is more than most " + w.most));
    }

    /** Thick ice on the water round what stands in it at the waterline: {@code wide} blocks at most, {@code deep} at the hull and one at its ragged edge. */
    public record Ice(int wide, int deep) {
        static final Codec<Ice> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 32).fieldOf("wide").forGetter(Ice::wide),
                Codec.intRange(1, 8).fieldOf("deep").forGetter(Ice::deep)
        ).apply(i, Ice::new));
    }

    /** A strip of {@code block} on the water, {@code wide} across, from the building's middle to {@code reach} blocks beyond that side of it (as the template is drawn); through the skirt, too. */
    public record Lane(Direction side, int reach, int wide, BlockState block) {
        static final Codec<Lane> CODEC = RecordCodecBuilder.create(i -> i.group(
                Direction.CODEC.validate(d -> d.getAxis().isHorizontal() ? DataResult.success(d) : DataResult.error(() -> "lane: no side " + d)).fieldOf("side").forGetter(Lane::side),
                ExtraCodecs.POSITIVE_INT.fieldOf("reach").forGetter(Lane::reach),
                ExtraCodecs.POSITIVE_INT.fieldOf("wide").forGetter(Lane::wide),
                BlockState.CODEC.fieldOf("block").forGetter(Lane::block)
        ).apply(i, Lane::new));
    }

    /**
     * A small template of its own by the building, a buoy: its north-west corner {@code x}, {@code z} blocks from the
     * building's (as both are drawn; it is turned with the building), {@code sunk} of its layers under the top block of the
     * water. Left out where the water is not deep enough for it, or land.
     *
     * <p>One of the {@code bed} is a single block, on the ground under what the building's templates write, however deep that is.
     * {@code processors}: what a template goes through as it is placed, as those of a pool do; how a block of a mod that may not
     * be there comes to be in it ({@link OtherModsProcessor}).
     */
    public record Outlying(ResourceLocation template, int x, int z, int sunk, boolean bed, Optional<Holder<StructureProcessorList>> processors) {
        static final Codec<Outlying> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("template").forGetter(Outlying::template),
                Codec.INT.fieldOf("x").forGetter(Outlying::x),
                Codec.INT.fieldOf("z").forGetter(Outlying::z),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("sunk", 0).forGetter(Outlying::sunk),
                Codec.BOOL.optionalFieldOf("bed", false).forGetter(Outlying::bed),
                StructureProcessorType.LIST_CODEC.optionalFieldOf("processors").forGetter(Outlying::processors)
        ).apply(i, Outlying::new));

        /** Where the corner of its template goes beside a building that takes up {@code box}, turned; {@code top}: the top block of the water. */
        private BlockPos at(BoundingBox box, Rotation turned, int top) {
            return switch (turned) {
                case NONE -> new BlockPos(box.minX() + x, top - sunk, box.minZ() + z);
                case CLOCKWISE_90 -> new BlockPos(box.maxX() - z, top - sunk, box.minZ() + x);
                case CLOCKWISE_180 -> new BlockPos(box.maxX() - x, top - sunk, box.maxZ() - z);
                case COUNTERCLOCKWISE_90 -> new BlockPos(box.minX() + z, top - sunk, box.maxZ() - x);
            };
        }
    }

    /**
     * Keeps it off the buildings of another structure set (a {@code minecraft:random_spread}), wherever that may put one:
     * none of them reaches further than {@code reach} blocks from the corner of the chunk the set picked. Vanilla's
     * {@code exclusion_zone} does not ask whether that set has anything for the place: most of the sea is too shallow for a monument.
     */
    public record Apart(ResourceLocation set, int reach) {
        static final Codec<Apart> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("set").forGetter(Apart::set),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("reach").forGetter(Apart::reach)
        ).apply(i, Apart::new));

        boolean clear(Sea sea, BoundingBox box) {
            GenerationContext c = sea.c;
            StructureSet others = c.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(set);
            if (others == null) return true; // of a mod that is not there
            if (!(others.placement() instanceof RandomSpreadStructurePlacement grid)) throw new IllegalStateException("apart: " + set + " is no structure set spread at random");
            int cell = grid.spacing() * 16;
            for (int x = Math.floorDiv(box.minX() - reach, cell); x <= Math.floorDiv(box.maxX() + reach, cell); x++) {
                for (int z = Math.floorDiv(box.minZ() - reach, cell); z <= Math.floorDiv(box.maxZ() + reach, cell); z++) {
                    ChunkPos there = grid.getPotentialStructureChunk(c.seed(), x * grid.spacing(), z * grid.spacing());
                    if (box.intersects(there.getMinBlockX() - reach, there.getMinBlockZ() - reach, there.getMinBlockX() + reach, there.getMinBlockZ() + reach)
                            && grid.applyAdditionalChunkRestrictions(there.x, there.z, c.seed()) && mayHave(sea, others, there)) return false;
                }
            }
            return true;
        }

        /** Whether one of them has its biome there, or in a chunk beside it, where ours go if they must. */
        private static boolean mayHave(Sea sea, StructureSet others, ChunkPos there) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    Holder<Biome> biome = sea.biome(there.getMiddleBlockX() + 16 * x, there.getMiddleBlockZ() + 16 * z);
                    if (others.structures().stream().anyMatch(entry -> entry.structure().value().biomes().contains(biome))) return true;
                }
            }
            return false;
        }
    }

    public static final MapCodec<SeaStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            JigsawStructure.CODEC.forGetter(s -> s.building),
            StringRepresentable.fromEnum(Seat::values).optionalFieldOf("seat", Seat.SURFACE).forGetter(s -> s.seat),
            Water.CODEC.fieldOf("water").forGetter(s -> s.water),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("slope", 4).forGetter(s -> s.slope),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("shore", 16).forGetter(s -> s.shore),
            Codec.floatRange(0, 1).optionalFieldOf("icebergs", 1f).forGetter(s -> s.icebergs),
            Codec.BOOL.optionalFieldOf("clear", false).forGetter(s -> s.clear),
            Apart.CODEC.listOf().optionalFieldOf("apart", List.of()).forGetter(s -> s.apart),
            Codec.BOOL.optionalFieldOf("legs", false).forGetter(s -> s.legs),
            Ice.CODEC.optionalFieldOf("ice").forGetter(s -> s.ice),
            Lane.CODEC.optionalFieldOf("lane").forGetter(s -> s.lane),
            Outlying.CODEC.listOf().optionalFieldOf("outlying", List.of()).forGetter(s -> s.outlying),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beyond", 0).forGetter(s -> s.beyond)
    ).apply(i, SeaStructure::new));

    private final JigsawStructure building;
    private final Seat seat;
    private final Water water;
    private final int slope, shore;
    private final float icebergs;
    /** Whether the icebergs that do stand in it go: see {@link #bergs}. */
    private final boolean clear;
    private final List<Apart> apart;
    private final boolean legs;
    private final Optional<Ice> ice;
    private final Optional<Lane> lane;
    private final List<Outlying> outlying;
    /** How far from 0,0 the world begins to have it ({@link LevelGroundStructure#tooNear}). */
    private final int beyond;

    private SeaStructure(JigsawStructure building, Seat seat, Water water, int slope, int shore, float icebergs, boolean clear, List<Apart> apart, boolean legs, Optional<Ice> ice, Optional<Lane> lane,
                         List<Outlying> outlying, int beyond) {
        super(new StructureSettings(building.biomes(), building.spawnOverrides(), building.step(), building.terrainAdaptation()));
        this.building = building;
        this.seat = seat;
        this.water = water;
        this.slope = slope;
        this.shore = shore;
        this.icebergs = icebergs;
        this.clear = clear;
        this.apart = apart;
        this.legs = legs;
        this.ice = ice;
        this.lane = lane;
        this.outlying = outlying;
        this.beyond = beyond;
    }

    public int beyond() {
        return beyond;
    }

    public Seat seat() {
        return seat;
    }

    public Water water() {
        return water;
    }

    /** How uneven the bed under it may be, if that is where it stands. */
    public int slope() {
        return slope;
    }

    public int shore() {
        return shore;
    }

    /**
     * Whether it minds icebergs: then the game's small ones and its blue ice do not begin where they would reach it
     * ({@code IcebergFeatureMixin}). The chunks beside it that are made after it would have them grow into its rooms.
     */
    public boolean keepsIcebergsOff() {
        return icebergs < 1;
    }

    public Optional<Ice> ice() {
        return ice;
    }

    public List<Apart> apart() {
        return apart;
    }

    /** The sea as it is before there are chunks. What was looked at is kept. */
    private static final class Sea {
        private final GenerationContext c;
        private final int level;
        private final Map<Long, Integer> depths = new HashMap<>();
        private final Map<Long, Holder<Biome>> biomes = new HashMap<>();

        Sea(GenerationContext c) {
            this.c = c;
            level = c.chunkGenerator().getSeaLevel();
        }

        Holder<Biome> biome(int x, int z) {
            int qx = QuartPos.fromBlock(x), qz = QuartPos.fromBlock(z);
            return biomes.computeIfAbsent(ChunkPos.asLong(qx, qz), k -> c.biomeSource().getNoiseBiome(qx, QuartPos.fromBlock(level), qz, c.randomState().sampler()));
        }

        /** How many blocks of water lie over the bed; not more than 0 on land. A look costs a hundred times one at a biome. */
        int depth(int x, int z) {
            return depths.computeIfAbsent(ChunkPos.asLong(x, z), k -> level - c.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, c.heightAccessor(), c.randomState()));
        }

        boolean iceberg(int x, int z) {
            Holder<Biome> biome = biome(x, z);
            return (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)) && SeaStructure.iceberg(c.randomState(), biome.value(), x, z) > 0;
        }
    }

    /** The building turned one way: the salt it is made with, and where it is from its chunk's corner. */
    private record Way(int salt, BoundingBox box) {}

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        if (byHand(c)) return ways(c, 1).stream().findFirst().map(way -> build(c, way, c.chunkPos(), seat == Seat.SURFACE ? c.chunkGenerator().getSeaLevel() - 1
                : c.chunkGenerator().getBaseHeight(c.chunkPos().getMiddleBlockX(), c.chunkPos().getMiddleBlockZ(), Heightmap.Types.OCEAN_FLOOR_WG, c.heightAccessor(), c.randomState()) - 1));
        if (LevelGroundStructure.tooNear(this, c, beyond)) return Optional.empty();
        Sea sea = new Sea(c);
        List<Way> ways = null;
        // The nearest first: the one itself, the four beside it, then the corners.
        for (int far = 0; far <= 2; far++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (Math.abs(x) + Math.abs(z) != far) continue;
                    ChunkPos chunk = new ChunkPos(c.chunkPos().x + x, c.chunkPos().z + z);
                    if (!c.validBiome().test(sea.biome(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()))) continue;
                    // The same in every chunk, so they are put together once; on land never.
                    if (ways == null) ways = ways(c, Rotation.values().length);
                    for (Way way : ways) {
                        Optional<Integer> ground = ground(sea, way.box.moved(chunk.getMinBlockX(), 0, chunk.getMinBlockZ()));
                        if (ground.isPresent()) return Optional.of(build(c, way, chunk, ground.get()));
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Whether there is nothing but sea for {@code out} blocks round the chunk the set picked. For what stands on land, or half on it:
     * out there it need not look for ground, which some kinds did for a quarter of a second in every cell of their set. Of a shore
     * the biome goes on being the sea's for a little way up the land.
     */
    static boolean openSea(GenerationContext c, int out) {
        int y = QuartPos.fromBlock(c.chunkGenerator().getSeaLevel()), middleX = c.chunkPos().getMiddleBlockX(), middleZ = c.chunkPos().getMiddleBlockZ();
        for (int x = middleX - out; x <= middleX + out; x += STEP) {
            for (int z = middleZ - out; z <= middleZ + out; z += STEP) {
                if (!c.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), y, QuartPos.fromBlock(z), c.randomState().sampler()).is(BiomeTags.IS_OCEAN)) return false;
            }
        }
        return true;
    }

    /** Whether somebody puts it there with {@code /place}, which takes any biome: then there it is, whatever the sea is like. */
    private boolean byHand(GenerationContext c) {
        return LevelGroundStructure.byHand(this, c);
    }

    /** Up to {@code most} of the four ways it can be turned, in an order by chance. */
    private List<Way> ways(GenerationContext c, int most) {
        List<Way> ways = new ArrayList<>();
        EnumSet<Rotation> had = EnumSet.noneOf(Rotation.class);
        for (int k = 0; k < ATTEMPTS && had.size() < most; k++) {
            // Far apart: from seeds in a row the first thing drawn is the same, and the first thing a jigsaw draws is how it is turned.
            int salt = SALT + k * 0x9E3779B9;
            if (!had.add(Rotation.getRandom(random(c, salt)))) continue;
            Optional<StructurePiecesBuilder> pieces = pieces(c, salt, c.chunkPos());
            if (pieces.isEmpty() || pieces.get().isEmpty()) continue;
            BoundingBox box = pieces.get().getBoundingBox();
            Way way = new Way(salt, box.moved(-c.chunkPos().getMinBlockX(), 0, -c.chunkPos().getMinBlockZ()));
            seenWhole(way.box, pieces.get().build().pieces().getFirst().getRotation(), c.structureTemplateManager());
            ways.add(way);
        }
        return ways;
    }

    /** The game would cut off without a word what lies further from the chunk it starts in: say so to whoever draws it. */
    private void seenWhole(BoundingBox box, Rotation turned, StructureTemplateManager templates) {
        BoundingBox all = ice.map(i -> box.inflatedBy(i.wide)).orElse(box);
        if (lane.isPresent()) all = BoundingBox.encapsulatingBoxes(List.of(all, box.moved(turned.rotate(lane.get().side).getStepX() * lane.get().reach, 0, turned.rotate(lane.get().side).getStepZ() * lane.get().reach))).orElseThrow();
        for (Outlying o : outlying) all = BoundingBox.encapsulatingBoxes(List.of(all, templates.getOrCreate(o.template).getBoundingBox(new StructurePlaceSettings().setRotation(turned), o.at(box, turned, 0)))).orElseThrow();
        // It may stand a chunk further on.
        if (Math.min(all.minX(), all.minZ()) < 16 - SEEN || Math.max(all.maxX(), all.maxZ()) >= SEEN) {
            throw new IllegalStateException("A structure of the sea reaches from " + all.minX() + ", " + all.minZ() + " to " + all.maxX() + ", " + all.maxZ() + " of its chunk's corner, turned " + turned + ": the game shows it only from "
                    + (16 - SEEN) + " to " + (SEEN - 1) + ". Move its anchor, or draw its lane and what lies round it in");
        }
    }

    private static WorldgenRandom random(GenerationContext c, int salt) {
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureWithSalt(c.seed(), c.chunkPos().x, c.chunkPos().z, salt);
        return random;
    }

    private Optional<StructurePiecesBuilder> pieces(GenerationContext c, int salt, ChunkPos chunk) {
        return building.findGenerationPoint(new GenerationContext(c.registryAccess(), c.chunkGenerator(), c.biomeSource(), c.randomState(), c.structureTemplateManager(),
                random(c, salt), c.seed(), chunk, c.heightAccessor(), c.validBiome())).map(GenerationStub::getPiecesBuilder);
    }

    private GenerationStub build(GenerationContext c, Way way, ChunkPos chunk, int ground) {
        StructurePiecesBuilder pieces = pieces(c, way.salt, chunk).orElseThrow();
        // By hand in a world with no depth to it: as low as it goes.
        int under = LevelGroundStructure.groundFloor(pieces.build().pieces()) - pieces.getBoundingBox().minY();
        LevelGroundStructure.midway(pieces, Math.max(ground, c.heightAccessor().getMinBuildHeight() + 1 + under));
        return new GenerationStub(new BlockPos(chunk.getMiddleBlockX(), c.chunkGenerator().getSeaLevel(), chunk.getMiddleBlockZ()), Either.right(pieces));
    }

    /** The height its {@code ground_level} is to have if it may stand in {@code box}. What costs least is asked first. */
    private Optional<Integer> ground(Sea sea, BoundingBox box) {
        for (int x : looks(box.minX() - shore, box.maxX() + shore, STEP)) {
            for (int z : looks(box.minZ() - shore, box.maxZ() + shore, STEP)) {
                Holder<Biome> biome = sea.biome(x, z);
                if (!biome.is(BiomeTags.IS_OCEAN) || over(box, x, z) && !sea.c.validBiome().test(biome)) return Optional.empty();
            }
        }
        ChunkGenerator land = sea.c.chunkGenerator();
        if (TownQuery.get().touches(land, box) || TownQuery.get().touchesRoad(land, box)) return Optional.empty();
        for (Apart from : apart) if (!from.clear(sea, box)) return Optional.empty();
        if (icebergs < 1) {
            int looks = 0, there = 0;
            for (int x : looks(box.minX(), box.maxX(), 4)) {
                for (int z : looks(box.minZ(), box.maxZ(), 4)) {
                    looks++;
                    if (sea.iceberg(x, z)) there++;
                }
            }
            if (there > icebergs * looks) return Optional.empty();
        }
        int[] xs = looks(box.minX(), box.maxX(), step(box)), zs = looks(box.minZ(), box.maxZ(), step(box));
        // The corners and the middle first: they are the likeliest to differ.
        for (int x : new int[] {xs[0], xs[xs.length / 2], xs[xs.length - 1]}) for (int z : new int[] {zs[0], zs[zs.length / 2], zs[zs.length - 1]}) if (!deep(sea, x, z)) return Optional.empty();
        int[] depths = new int[xs.length * zs.length];
        int n = 0;
        for (int x : xs) {
            for (int z : zs) {
                if (!deep(sea, x, z)) return Optional.empty();
                depths[n++] = sea.depth(x, z);
            }
        }
        if (seat == Seat.SURFACE) return Optional.of(sea.level - 1);
        Arrays.sort(depths);
        return depths[n - 1] - depths[0] > slope ? Optional.empty() : Optional.of(sea.level - depths[n / 2] - 1);
    }

    private boolean deep(Sea sea, int x, int z) {
        int depth = sea.depth(x, z);
        return depth >= water.least && depth <= water.most;
    }

    /** What stands on the bed is looked at as closely as it is small: it is put level with what is seen. */
    private int step(BoundingBox box) {
        return seat == Seat.SURFACE ? STEP : Math.clamp(Integer.highestOneBit(Math.min(box.getXSpan(), box.getZSpan())), 4, STEP);
    }

    /** The lines of the world's grid from the last before {@code min} to the first after {@code max}. */
    private static int[] looks(int min, int max, int step) {
        int first = Math.floorDiv(min, step), last = Math.ceilDiv(max, step);
        int[] at = new int[last - first + 1];
        for (int i = 0; i < at.length; i++) at[i] = (first + i) * step;
        return at;
    }

    /** Whether that is over the building, or on the lines round it. */
    private static boolean over(BoundingBox box, int x, int z) {
        return x > box.minX() - STEP && x < box.maxX() + STEP && z > box.minZ() - STEP && z < box.maxZ() + STEP;
    }

    /**
     * How high over the sea an iceberg stands there once the ground is laid, 0 if there is none; under water it goes seven
     * blocks deeper than that. {@code getBaseHeight} knows nothing of them. As {@code SurfaceSystem.frozenOceanExtension} has it.
     */
    public static int iceberg(RandomState noise, Biome biome, int x, int z) {
        double body = Math.min(Math.abs(noise.getOrCreateNoise(Noises.ICEBERG_SURFACE).getValue(x, 0, z) * 8.25), at(noise.getOrCreateNoise(Noises.ICEBERG_PILLAR), x, z, 1.28) * 15);
        if (body <= 1.8) return 0;
        double high = Math.min(body * body * 1.2, Math.ceil(Math.abs(at(noise.getOrCreateNoise(Noises.ICEBERG_PILLAR_ROOF), x, z, 1.17) * 1.5) * 40) + 14);
        if (biome.shouldMeltFrozenOceanIcebergSlightly(new BlockPos(x, 63, z))) high -= 2;
        return high > 2 ? (int) high : 0;
    }

    private static double at(NormalNoise noise, int x, int z, double scale) {
        return noise.getValue(x * scale, 0, z * scale);
    }

    // ----- What it writes beyond its templates

    /** How far beyond its templates anything of it may be, to all sides alike: so its middle stays where it is. */
    @Override
    public BoundingBox adjustBoundingBox(BoundingBox box) {
        int out = Math.max(ice.map(Ice::wide).orElse(0), lane.map(Lane::reach).orElse(0));
        if (keepsIcebergsOff()) out = Math.max(out, SMALL_BERG);
        int narrow = Math.min(box.getXSpan(), box.getZSpan());
        // To the far side of the thing itself, which is small. What lies on the bed lies under the building.
        for (Outlying o : outlying) if (!o.bed) out = Math.max(out, Math.max(Math.max(-o.x, -o.z), Math.max(o.x, o.z) - narrow + 16));
        return super.adjustBoundingBox(box).inflatedBy(out);
    }

    @Override
    public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos chunkPos, PiecesContainer pieces) {
        if (pieces.isEmpty() || !clear && !legs && ice.isEmpty() && lane.isEmpty() && outlying.isEmpty()) return;
        List<StructurePiece> list = pieces.pieces();
        BoundingBox box = pieces.calculateBoundingBox();
        Rotation turned = list.getFirst().getRotation();
        int wide = ice.map(Ice::wide).orElse(0), top = seat == Seat.SURFACE ? LevelGroundStructure.groundFloor(list) : generator.getSeaLevel() - 1;
        Drawn drawn = new Drawn(level.getLevel().getStructureManager(), list, chunk, wide);
        if (clear) bergs(level, drawn, box, chunk, top);
        if (legs) legs(level, drawn, box, chunk);
        if (ice.isPresent() || lane.isPresent()) ice(level, drawn, box, turned, chunk, top);
        for (Outlying o : outlying) put(level, generator, random, o, box, turned, chunk, top);
    }

    /**
     * Of the icebergs, what stands over and under what the templates write in the sea's top layer, down to the bed: a hull lies in her own ice then, and none stands on
     * her deck or in the way of who dives. Elsewhere in her square they stay; where they are cut off is as ragged as the edge of what is drawn.
     */
    private static void bergs(WorldGenLevel level, Drawn drawn, BoundingBox box, BoundingBox chunk, int top) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), box.minX()); x <= Math.min(chunk.maxX(), box.maxX()); x++) {
            for (int z = Math.max(chunk.minZ(), box.minZ()); z <= Math.min(chunk.maxZ(), box.maxZ()); z++) {
                if (!drawn.writes(x, top, z)) continue;
                for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > top; y--) {
                    if (!drawn.writes(x, y, z) && berg(level.getBlockState(pos.set(x, y, z)))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                for (int y = top - 1; y >= level.getMinBuildHeight(); y--) {
                    if (drawn.writes(x, y, z)) continue;
                    BlockState there = level.getBlockState(pos.set(x, y, z));
                    if (berg(there)) level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    else if (there.getFluidState().isEmpty()) break;
                }
            }
        }
    }

    /** What icebergs are of, and what lies on them. */
    private static boolean berg(BlockState state) {
        return state.is(BlockTags.ICE) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW);
    }

    /** From each leg in the lowest layer straight down to the bed, through water and icebergs. */
    private static void legs(WorldGenLevel level, Drawn drawn, BoundingBox box, BoundingBox chunk) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), box.minX()); x <= Math.min(chunk.maxX(), box.maxX()); x++) {
            for (int z = Math.max(chunk.minZ(), box.minZ()); z <= Math.min(chunk.maxZ(), box.maxZ()); z++) {
                BlockState leg = level.getBlockState(pos.set(x, box.minY(), z));
                if (!leg.is(LEGS) || !drawn.writes(x, box.minY(), z)) continue;
                for (int y = box.minY() - 1; y >= level.getMinBuildHeight(); y--) {
                    BlockState there = level.getBlockState(pos.set(x, y, z));
                    boolean wet = !there.getFluidState().isEmpty() || there.is(BlockTags.ICE);
                    if (!wet && !there.canBeReplaced()) break;
                    level.setBlock(pos, leg.trySetValue(BlockStateProperties.WATERLOGGED, wet), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** The lane, and the skirt beside it. Only on water: what the templates say of a cell stands, a hole in the ice too. */
    private void ice(WorldGenLevel level, Drawn drawn, BoundingBox box, Rotation turned, BoundingBox chunk, int top) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int wide = ice.map(Ice::wide).orElse(0), across = 16 + 2 * wide;
        boolean[] hull = new boolean[across * across];
        if (wide > 0) for (int i = 0; i < hull.length; i++) hull[i] = drawn.stands(chunk.minX() - wide + i % across, top, chunk.minZ() - wide + i / across);
        for (int x = chunk.minX(); x <= chunk.maxX(); x++) {
            for (int z = chunk.minZ(); z <= chunk.maxZ(); z++) {
                if (drawn.writes(x, top, z)) continue;
                if (lane.isPresent() && inLane(lane.get(), box, turned, x, z)) {
                    if (gives(level.getBlockState(pos.set(x, top, z)))) level.setBlock(pos, lane.get().block, Block.UPDATE_CLIENTS);
                    continue;
                }
                if (wide == 0) continue;
                double off = Double.MAX_VALUE;
                for (int dx = -wide; dx <= wide; dx++) {
                    for (int dz = -wide; dz <= wide; dz++) if (hull[x - chunk.minX() + wide + dx + across * (z - chunk.minZ() + wide + dz)]) off = Math.min(off, dx * dx + dz * dz);
                }
                double edge = wide * (0.72 + 0.28 * (0.7 * RAGGED.getValue(x / 7.0, z / 7.0) + 0.3 * RAGGED.getValue(x / 2.5, z / 2.5)));
                double left = 1 - (Math.sqrt(off) - 1) / edge;
                if (left <= 0) continue;
                for (int y = top; y > top - Math.max(1, Math.round(ice.get().deep * left)); y--) {
                    if (drawn.writes(x, y, z) || !gives(level.getBlockState(pos.set(x, y, z)))) continue;
                    boolean clear = y == top && RAGGED.getValue(x / 5.0 + 100, z / 5.0) > 0.3;
                    level.setBlock(pos, (clear ? LandBlocks.SHORE_ICE.get() : Blocks.PACKED_ICE).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** Water, or the thin ice the game may have laid on it if this is done to a world that is there. */
    private static boolean gives(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(Blocks.ICE);
    }

    private static boolean inLane(Lane lane, BoundingBox box, Rotation turned, int x, int z) {
        Direction side = turned.rotate(lane.side);
        boolean alongX = side.getAxis() == Direction.Axis.X;
        // Twice the way from the middle: there may be no block in the middle.
        int along = 2 * (alongX ? x : z) - (alongX ? box.minX() + box.maxX() : box.minZ() + box.maxZ());
        int aside = 2 * (alongX ? z : x) - (alongX ? box.minZ() + box.maxZ() : box.minX() + box.maxX());
        if (side.getAxisDirection() == Direction.AxisDirection.NEGATIVE) along = -along;
        int half = alongX ? box.getXSpan() : box.getZSpan();
        // Its banks have crept in a little, here and there, and its end is where the ice closed first.
        double in = 1.5 * (1 + RAGGED.getValue(x / 6.0, z / 6.0));
        return along > 0 && along < half + 2 * (lane.reach - 2 * in) && Math.abs(aside) < lane.wide - in;
    }

    private void put(WorldGenLevel level, ChunkGenerator generator, RandomSource random, Outlying o, BoundingBox box, Rotation turned, BoundingBox chunk, int top) {
        StructureTemplate template = level.getLevel().getStructureManager().getOrCreate(o.template);
        BlockPos at = o.at(box, turned, top);
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turned).setBoundingBox(chunk).setKnownShape(true).setLiquidSettings(LiquidSettings.APPLY_WATERLOGGING);
        o.processors.ifPresent(list -> list.value().list().forEach(settings::addProcessor));
        if (o.bed) {
            if (!chunk.isInside(at.getX(), chunk.minY(), at.getZ())) return;
            BlockPos.MutableBlockPos bed = at.atY(box.minY() + 1).mutable();
            while (bed.getY() > level.getMinBuildHeight() && level.getFluidState(bed.move(Direction.DOWN)).is(FluidTags.WATER)) {}
            BlockPos on = bed.above();
            if (level.getFluidState(on).is(FluidTags.WATER)) template.placeInWorld(level, on, on, settings, random, Block.UPDATE_CLIENTS);
            return;
        }
        BoundingBox its = template.getBoundingBox(settings, at);
        // Of the bed, not of what is there: it may lie in two chunks, and one of them may be done.
        if (!its.intersects(chunk) || generator.getBaseHeight(its.getCenter().getX(), its.getCenter().getZ(), Heightmap.Types.OCEAN_FLOOR_WG, level, level.getLevel().getChunkSource().randomState()) > its.minY()) return;
        template.placeInWorld(level, at, at, settings, random, Block.UPDATE_CLIENTS);
    }

    @Override
    public StructureType<?> type() {
        return LevelGroundStructure.SEA_TYPE.get();
    }
}
