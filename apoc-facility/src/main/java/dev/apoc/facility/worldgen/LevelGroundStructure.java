package dev.apoc.facility.worldgen;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.service.TownQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vanilla's {@code minecraft:jigsaw}, but only where the ground is fit to build on: dry all over the building (water above
 * the sea does not count), and no more than {@code max_slope} blocks from its lowest to its highest. Vanilla looks at the
 * middle alone, and puts half of a wide building in a hillside, or in a lake. If the ground where it would stand will not do it looks in the chunks
 * round that one; and if none will, the structure set tries another of its structures.
 *
 * <p>So a building may stand a chunk nearer to the next than the set's {@code separation} says, and so may that one.
 *
 * <p>Never in a town ({@link TownQuery}), whose streets and houses are there before it and would be under it; nor so near
 * one that the land made to meet the building would bury them. Nor where a highway runs from town to town. It may stand
 * right beside one, unless it says {@code earthwork}: under a highway's deck the land is not shaped, and its bank would end
 * there in a drop or a wall of earth.
 *
 * <p>A building bigger than a cell of its structure set says so with {@code room} ({@link Room}): the buildings round it
 * would otherwise stand on it.
 *
 * <p>A building that may stand on steeper ground says {@code earthwork} ({@link Earthwork.Settings}): its ground floor is put midway
 * between the lowest and the highest ground under it, not where its first piece happens to be, and the land is made to meet
 * it ({@link Earthwork}). Such a building may also stand partly over water, lower than its ground floor, which is filled.
 */
public final class LevelGroundStructure extends Structure {
    /** The ground is looked at this often, in blocks, and at the building's corners. */
    private static final int STEP = 8;

    static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, ApocFacility.MODID);

    public static final MapCodec<LevelGroundStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            JigsawStructure.CODEC.forGetter(s -> s.building),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("max_slope").forGetter(s -> s.maxSlope),
            Room.CODEC.optionalFieldOf("room").forGetter(s -> s.room),
            Earthwork.Settings.CODEC.optionalFieldOf("earthwork").forGetter(s -> s.earthwork),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beyond", 0).forGetter(s -> s.beyond)
    ).apply(i, LevelGroundStructure::new));
    private static final Supplier<StructureType<LevelGroundStructure>> TYPE = TYPES.register("level_ground", () -> () -> CODEC);
    static final Supplier<StructureType<CoastalStructure>> COASTAL_TYPE = TYPES.register("coastal", () -> () -> CoastalStructure.CODEC);
    static final Supplier<StructureType<SeaStructure>> SEA_TYPE = TYPES.register("sea", () -> () -> SeaStructure.CODEC);

    private final JigsawStructure building;
    private final int maxSlope;
    private final Optional<Room> room;
    private final Optional<Earthwork.Settings> earthwork;
    private final int beyond;

    /** @param beyond how far from 0,0 the world begins to have it, in blocks ({@link #tooNear}) */
    public LevelGroundStructure(JigsawStructure building, int maxSlope, Optional<Room> room, Optional<Earthwork.Settings> earthwork, int beyond) {
        super(new StructureSettings(building.biomes(), building.spawnOverrides(), building.step(), building.terrainAdaptation()));
        this.building = building;
        this.maxSlope = maxSlope;
        this.room = room;
        this.earthwork = earthwork;
        this.beyond = beyond;
    }

    public int beyond() {
        return beyond;
    }

    /**
     * Whether {@code c} asks nearer to 0,0 than {@code beyond}: the world has the greatest buildings only from some way out
     * (decided item 96). A set that finds one refused draws another of its own instead, so a place is never left empty for
     * it. One put by hand may stand anywhere.
     */
    static boolean tooNear(Structure of, GenerationContext c, int beyond) {
        if (beyond == 0) return false;
        long x = c.chunkPos().getMiddleBlockX(), z = c.chunkPos().getMiddleBlockZ();
        return x * x + z * z < (long) beyond * beyond && !byHand(of, c);
    }

    /** Whether {@code /place} asks: it is the only one content with any biome. */
    static boolean byHand(Structure of, GenerationContext c) {
        return c.heightAccessor() instanceof ServerLevel && c.registryAccess().lookupOrThrow(Registries.BIOME).get(Biomes.THE_VOID)
                .filter(v -> !of.biomes().contains(v) && c.validBiome().test(v)).isPresent();
    }

    public int maxSlope() {
        return maxSlope;
    }

    public Optional<Earthwork.Settings> earthwork() {
        return earthwork;
    }

    /** How far out from the building the land is made to meet it, if it says {@code earthwork}. */
    public int bank() {
        return Earthwork.bank(maxSlope);
    }

    public Optional<Room> room() {
        return room;
    }

    /**
     * Where a building bigger than a cell of {@code set} (a {@code minecraft:random_spread}) may stand: in every other cell
     * each way alone, those whose x and z are both even, so that two such are never neighbours; and only where none of the
     * eight cells round it could put a building on it. Their buildings start in the chunk the set picks in their cell or in
     * one beside it, and reach {@code reach} blocks from that chunk's corner at most, any way.
     */
    public record Room(ResourceLocation set, int reach) {
        static final Codec<Room> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("set").forGetter(Room::set),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("reach").forGetter(Room::reach)
        ).apply(i, Room::new));

        private RandomSpreadStructurePlacement grid(GenerationContext c) {
            StructureSet s = c.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(set);
            if (s != null && s.placement() instanceof RandomSpreadStructurePlacement grid) return grid;
            throw new IllegalStateException("room: " + set + " is no structure set spread at random");
        }

        /** Whether the cell of the chunk the set picked is one of those it may stand in. */
        boolean mayStandIn(GenerationContext c) {
            RandomSpreadStructurePlacement grid = grid(c);
            return Math.floorMod(Math.floorDiv(c.chunkPos().x, grid.spacing()), 2) == 0 && Math.floorMod(Math.floorDiv(c.chunkPos().z, grid.spacing()), 2) == 0;
        }

        /** Whether nothing the cells round could build reaches {@code box}. */
        boolean clear(GenerationContext c, BoundingBox box) {
            RandomSpreadStructurePlacement grid = grid(c);
            int cellX = Math.floorDiv(c.chunkPos().x, grid.spacing()), cellZ = Math.floorDiv(c.chunkPos().z, grid.spacing());
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    ChunkPos there = grid.getPotentialStructureChunk(c.seed(), (cellX + x) * grid.spacing(), (cellZ + z) * grid.spacing());
                    int far = 16 + reach;
                    if (box.intersects(there.getMinBlockX() - far, there.getMinBlockZ() - far, there.getMinBlockX() + far, there.getMinBlockZ() + far)) return false;
                }
            }
            return true;
        }
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (tooNear(this, context, beyond) || room.isPresent() && !room.get().mayStandIn(context)) return Optional.empty();
        if (SeaStructure.openSea(context, 48)) return Optional.empty();
        Optional<GenerationStub> here = Optional.empty();
        // How far the building reaches from its chunk's corner. It is the same one in every chunk, so it is put together once, not nine times.
        BoundingBox[] reach = {null};
        // The ground looked at, by column: the chunks are two looks apart, so the nine mostly look at the same.
        Map<Long, int[]> looked = new HashMap<>();
        // The nearest first: the one itself, the four beside it, then the corners.
        for (int far = 0; far <= 2 && here.isEmpty(); far++) {
            for (int x = -1; x <= 1 && here.isEmpty(); x++) {
                for (int z = -1; z <= 1 && here.isEmpty(); z++) {
                    if (Math.abs(x) + Math.abs(z) == far) here = at(context, new ChunkPos(context.chunkPos().x + x, context.chunkPos().z + z), reach, looked);
                }
            }
        }
        return here;
    }

    /** The building started in {@code chunk}, if that is in one of its biomes and the ground there will do. */
    private Optional<GenerationStub> at(GenerationContext c, ChunkPos chunk, BoundingBox[] reach, Map<Long, int[]> looked) {
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureSeed(c.seed(), c.chunkPos().x, c.chunkPos().z);
        return building.findValidGenerationPoint(new GenerationContext(c.registryAccess(), c.chunkGenerator(), c.biomeSource(), c.randomState(),
                c.structureTemplateManager(), random, c.seed(), chunk, c.heightAccessor(), c.validBiome())).flatMap(stub -> {
            StructurePiecesBuilder pieces = null;
            if (reach[0] == null) {
                pieces = stub.getPiecesBuilder();
                reach[0] = pieces.getBoundingBox().moved(-chunk.getMinBlockX(), 0, -chunk.getMinBlockZ());
            }
            BoundingBox box = reach[0].moved(chunk.getMinBlockX(), 0, chunk.getMinBlockZ());
            if (room.isPresent() && !room.get().clear(c, box)) return Optional.empty();
            if (TownQuery.get().touches(c.chunkGenerator(), adjustBoundingBox(box))) return Optional.empty();
            if (TownQuery.get().touchesRoad(c.chunkGenerator(), earthwork.isPresent() ? adjustBoundingBox(box) : box)) return Optional.empty();
            int[] ground = ground(c, box, looked);
            if (ground == null) return Optional.empty();
            if (earthwork.isEmpty()) return Optional.of(pieces == null ? stub : new GenerationStub(stub.position(), Either.right(pieces)));
            // The heights are of the first block of air over the ground.
            StructurePiecesBuilder built = pieces == null ? stub.getPiecesBuilder() : pieces;
            midway(built, Math.floorDiv(ground[0] + ground[1], 2) - 1 - earthwork.get().sunk());
            return Optional.of(new GenerationStub(stub.position(), Either.right(built)));
        });
    }

    /**
     * The lowest and the highest ground under {@code box} (heights of the first air over it), if it is dry enough and slopes
     * no more than it may; else null.
     */
    private int[] ground(GenerationContext context, BoundingBox box, Map<Long, int[]> looked) {
        // The lowest, the highest; how many of the looks were at water, how many may be, and the highest water.
        int looks = 4 + Math.max(0, (box.maxX() - box.minX() - 1) / STEP) * Math.max(0, (box.maxZ() - box.minZ() - 1) / STEP);
        int[] heights = {Integer.MAX_VALUE, Integer.MIN_VALUE, 0, (int) (earthwork.map(Earthwork.Settings::water).orElse(0f) * looks), Integer.MIN_VALUE};
        // The corners first: they are the likeliest to differ, and each look costs.
        for (int x : new int[] {box.minX(), box.maxX()}) {
            for (int z : new int[] {box.minZ(), box.maxZ()}) if (!fit(context, x, z, heights, looked)) return null;
        }
        for (int x = box.minX() + STEP; x < box.maxX(); x += STEP) {
            for (int z = box.minZ() + STEP; z < box.maxZ(); z += STEP) if (!fit(context, x, z, heights, looked)) return null;
        }
        // No water higher than the ground floor, which is put midway.
        return heights[4] <= Math.floorDiv(heights[0] + heights[1], 2) ? heights : null;
    }

    /**
     * Moves the building up or down so that its ground floor is level with {@code ground}. The joints between its pieces go
     * with it: the land is shaped round them too ({@code Beardifier}).
     */
    static void midway(StructurePiecesBuilder pieces, int ground) {
        List<StructurePiece> list = pieces.build().pieces();
        int by = ground - groundFloor(list);
        for (StructurePiece piece : list) {
            piece.move(0, by, 0);
            if (piece instanceof PoolElementStructurePiece p) {
                List<JigsawJunction> joints = p.getJunctions();
                joints.replaceAll(j -> new JigsawJunction(j.getSourceX(), j.getSourceGroundY() + by, j.getSourceZ(), j.getDeltaY(), j.getDestProjection()));
            }
        }
    }

    /** The height of the layer of the building that is level with the ground: that of its first piece. */
    public static int groundFloor(List<StructurePiece> pieces) {
        StructurePiece first = pieces.getFirst();
        return first.getBoundingBox().minY() + (first instanceof PoolElementStructurePiece p ? p.getGroundLevelDelta() - 1 : 0);
    }

    @Override
    public BoundingBox adjustBoundingBox(BoundingBox box) {
        // The chunks that see the building are those this reaches: the bank too.
        return earthwork.isPresent() ? box.inflatedBy(Math.max(Earthwork.BEARD, bank())) : super.adjustBoundingBox(box);
    }

    @Override
    public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk,
                           ChunkPos chunkPos, PiecesContainer pieces) {
        if (earthwork.isEmpty() || pieces.isEmpty()) return;
        BoundingBox box = pieces.calculateBoundingBox();
        Earthwork.shape(level, box, groundFloor(pieces.pieces()) + earthwork.get().sunk(), bank(), chunk);
    }

    /** Whether one column will do, with what {@link #ground} has seen so far in {@code heights}. */
    private boolean fit(GenerationContext context, int x, int z, int[] heights, Map<Long, int[]> looked) {
        ChunkGenerator land = context.chunkGenerator();
        // The top, with water; and the top of the ground under the water, once it is asked for.
        int[] column = looked.computeIfAbsent(ChunkPos.asLong(x, z), k -> new int[] {
                land.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState()), Integer.MIN_VALUE});
        int top = column[0];
        heights[0] = Math.min(heights[0], top);
        heights[1] = Math.max(heights[1], top);
        if (heights[1] - heights[0] > maxSlope) return false;
        // Under water? Without earthwork only as low as the sea counts.
        if (earthwork.isEmpty() && top > land.getSeaLevel()) return true;
        if (column[1] == Integer.MIN_VALUE) column[1] = land.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
        if (column[1] >= top) return true;
        if (earthwork.isEmpty()) return false;
        heights[4] = Math.max(heights[4], top);
        return ++heights[2] <= heights[3];
    }

    @Override
    public StructureType<?> type() {
        return TYPE.get();
    }
}
