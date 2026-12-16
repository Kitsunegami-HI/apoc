package dev.apoc.facility.worldgen;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vanilla's {@code minecraft:jigsaw}, but only where the ground is fit to build on: dry all over the building, and no
 * more than {@code max_slope} blocks from its lowest to its highest. Vanilla looks at the middle alone, and puts half of
 * a wide building in a hillside, or in a lake. If the ground where it would stand will not do it looks in the chunks
 * round that one; and if none will, the structure set tries another of its structures.
 *
 * <p>So a building may stand a chunk nearer to the next than the set's {@code separation} says, and so may that one.
 *
 * <p>A building bigger than a cell of its structure set says so with {@code room} ({@link Room}): the buildings round it
 * would otherwise stand on it.
 */
public final class LevelGroundStructure extends Structure {
    /** The ground is looked at this often, in blocks, and at the building's corners. */
    private static final int STEP = 8;

    private static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, ApocFacility.MODID);

    public static final MapCodec<LevelGroundStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            JigsawStructure.CODEC.forGetter(s -> s.building),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("max_slope").forGetter(s -> s.maxSlope),
            Room.CODEC.optionalFieldOf("room").forGetter(s -> s.room)
    ).apply(i, LevelGroundStructure::new));
    private static final Supplier<StructureType<LevelGroundStructure>> TYPE = TYPES.register("level_ground", () -> () -> CODEC);

    private final JigsawStructure building;
    private final int maxSlope;
    private final Optional<Room> room;

    public LevelGroundStructure(JigsawStructure building, int maxSlope, Optional<Room> room) {
        super(new StructureSettings(building.biomes(), building.spawnOverrides(), building.step(), building.terrainAdaptation()));
        this.building = building;
        this.maxSlope = maxSlope;
        this.room = room;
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
        if (room.isPresent() && !room.get().mayStandIn(context)) return Optional.empty();
        Optional<GenerationStub> here = Optional.empty();
        // How far the building reaches from its chunk's corner. It is the same one in every chunk, so it is put together once, not nine times.
        BoundingBox[] reach = {null};
        // The nearest first: the one itself, the four beside it, then the corners.
        for (int far = 0; far <= 2 && here.isEmpty(); far++) {
            for (int x = -1; x <= 1 && here.isEmpty(); x++) {
                for (int z = -1; z <= 1 && here.isEmpty(); z++) {
                    if (Math.abs(x) + Math.abs(z) == far) here = at(context, new ChunkPos(context.chunkPos().x + x, context.chunkPos().z + z), reach);
                }
            }
        }
        return here;
    }

    /** The building started in {@code chunk}, if that is in one of its biomes and the ground there will do. */
    private Optional<GenerationStub> at(GenerationContext c, ChunkPos chunk, BoundingBox[] reach) {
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
            if (room.isPresent() && !room.get().clear(c, box) || !fit(c, box)) return Optional.empty();
            return Optional.of(pieces == null ? stub : new GenerationStub(stub.position(), Either.right(pieces)));
        });
    }

    private boolean fit(GenerationContext context, BoundingBox box) {
        int[] heights = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        // The corners first: they are the likeliest to differ, and each look costs.
        for (int x : new int[] {box.minX(), box.maxX()}) {
            for (int z : new int[] {box.minZ(), box.maxZ()}) if (!fit(context, x, z, heights)) return false;
        }
        for (int x = box.minX() + STEP; x < box.maxX(); x += STEP) {
            for (int z = box.minZ() + STEP; z < box.maxZ(); z += STEP) if (!fit(context, x, z, heights)) return false;
        }
        return true;
    }

    /** Whether one column will do, with the lowest and the highest so far in {@code heights}. */
    private boolean fit(GenerationContext context, int x, int z, int[] heights) {
        ChunkGenerator land = context.chunkGenerator();
        int top = land.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
        heights[0] = Math.min(heights[0], top);
        heights[1] = Math.max(heights[1], top);
        if (heights[1] - heights[0] > maxSlope) return false;
        // Under water? Only as low as the sea.
        return top > land.getSeaLevel() || land.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState()) >= top;
    }

    @Override
    public StructureType<?> type() {
        return TYPE.get();
    }
}
