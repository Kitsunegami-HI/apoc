package dev.apoc.facility.worldgen;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.lib.service.TownQuery;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

/**
 * Shoreline-detecting Jigsaw structure for coastal facilities (no desert variants).
 *
 * <p>Templates are built facing south toward the sea: {@code Z in [0, land_depth - 1]} is the landward shore zone, and
 * {@code Z >= land_depth} is the seaward harbor/pier zone. During world generation this structure probes nearby chunks
 * for a genuine shoreline (dry land + sea-level ocean water), tries candidate rotations until the landward half sits on
 * dry gently-sloped shore and the seaward half extends over sea-level water, aligns the template's {@code groundFloor}
 * with the waterline ({@code seaLevel - 1}), and extends pilings/quay walls downward to the seabed in {@link #afterPlace}.
 * A shore that is town land ({@link TownQuery}), or has a highway over it, is none for it.
 */
public final class CoastalStructure extends Structure {
    private static final int STEP = 8;
    private static final int MAX_FOUNDATION_DEPTH = 24;
    private static final int ROTATION_ATTEMPTS = 24;
    private static final long SALT = 0xC0A57L;

    public static final MapCodec<CoastalStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            JigsawStructure.CODEC.forGetter(s -> s.building),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("land_depth").forGetter(s -> s.landDepth),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("max_land_slope", 10).forGetter(s -> s.maxLandSlope),
            Codec.floatRange(0f, 1f).optionalFieldOf("min_land_share", 0.6f).forGetter(s -> s.minLandShare),
            Codec.floatRange(0f, 1f).optionalFieldOf("min_sea_share", 0.55f).forGetter(s -> s.minSeaShare),
            LevelGroundStructure.Room.CODEC.optionalFieldOf("room").forGetter(s -> s.room),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beyond", 0).forGetter(s -> s.beyond)
    ).apply(i, CoastalStructure::new));

    private final JigsawStructure building;
    private final int landDepth;
    private final int maxLandSlope;
    private final float minLandShare;
    private final float minSeaShare;
    private final Optional<LevelGroundStructure.Room> room;
    private final int beyond;

    public CoastalStructure(
            JigsawStructure building,
            int landDepth,
            int maxLandSlope,
            float minLandShare,
            float minSeaShare,
            Optional<LevelGroundStructure.Room> room,
            int beyond) {
        super(new StructureSettings(building.biomes(), building.spawnOverrides(), building.step(), building.terrainAdaptation()));
        this.building = building;
        this.landDepth = landDepth;
        this.maxLandSlope = maxLandSlope;
        this.minLandShare = minLandShare;
        this.minSeaShare = minSeaShare;
        this.room = room;
        this.beyond = beyond;
    }

    /** How far from 0,0 the world begins to have it ({@link LevelGroundStructure#tooNear}). */
    public int beyond() {
        return beyond;
    }

    public int landDepth() {
        return landDepth;
    }

    public float minLandShare() {
        return minLandShare;
    }

    public float minSeaShare() {
        return minSeaShare;
    }

    public Optional<LevelGroundStructure.Room> room() {
        return room;
    }

    /** The landward sub-box of {@code box} for a structure rotated by {@code rotation}. */
    public static BoundingBox landBox(BoundingBox box, Rotation rotation, int landDepth) {
        return switch (rotation) {
            case NONE -> new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), Math.min(box.maxZ(), box.minZ() + landDepth - 1));
            case CLOCKWISE_90 -> new BoundingBox(Math.max(box.minX(), box.maxX() - landDepth + 1), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            case CLOCKWISE_180 -> new BoundingBox(box.minX(), box.minY(), Math.max(box.minZ(), box.maxZ() - landDepth + 1), box.maxX(), box.maxY(), box.maxZ());
            case COUNTERCLOCKWISE_90 -> new BoundingBox(box.minX(), box.minY(), box.minZ(), Math.min(box.maxX(), box.minX() + landDepth - 1), box.maxY(), box.maxZ());
        };
    }

    /** The seaward sub-box of {@code box} for a structure rotated by {@code rotation}. */
    public static BoundingBox seaBox(BoundingBox box, Rotation rotation, int landDepth) {
        return switch (rotation) {
            case NONE -> new BoundingBox(box.minX(), box.minY(), Math.min(box.maxZ(), box.minZ() + landDepth), box.maxX(), box.maxY(), box.maxZ());
            case CLOCKWISE_90 -> new BoundingBox(box.minX(), box.minY(), box.minZ(), Math.max(box.minX(), box.maxX() - landDepth), box.maxY(), box.maxZ());
            case CLOCKWISE_180 -> new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), Math.max(box.minZ(), box.maxZ() - landDepth));
            case COUNTERCLOCKWISE_90 -> new BoundingBox(Math.min(box.maxX(), box.minX() + landDepth), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        };
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        boolean manual = isManualPlace(context);
        if (LevelGroundStructure.tooNear(this, context, beyond)) return Optional.empty();
        if (!manual && room.isPresent() && !room.get().mayStandIn(context)) return Optional.empty();
        if (!manual && SeaStructure.openSea(context, 96)) return Optional.empty();
        Map<Long, int[]> looked = new HashMap<>();
        for (int far = 0; far <= 2; far++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (Math.abs(x) + Math.abs(z) == far) {
                        Optional<GenerationStub> found = tryChunk(context, new ChunkPos(context.chunkPos().x + x, context.chunkPos().z + z), looked, manual);
                        if (found.isPresent()) return found;
                    }
                }
            }
        }
        return manual ? fallbackManualPlace(context) : Optional.empty();
    }

    /** True only when invoked by explicit {@code /place structure} ({@link ServerLevel} + all-biomes predicate). */
    private boolean isManualPlace(GenerationContext c) {
        if (!(c.heightAccessor() instanceof ServerLevel)) return false;
        return c.registryAccess().lookup(Registries.BIOME)
                .flatMap(reg -> reg.get(Biomes.THE_VOID))
                .map(voidBiome -> !this.biomes().contains(voidBiome) && c.validBiome().test(voidBiome))
                .orElse(false);
    }

    private Optional<GenerationStub> fallbackManualPlace(GenerationContext c) {
        ChunkPos chunk = c.chunkPos();
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureWithSalt(c.seed(), chunk.x, chunk.z, (int) SALT);
        Optional<GenerationStub> cand = building.findValidGenerationPoint(new GenerationContext(
                c.registryAccess(), c.chunkGenerator(), c.biomeSource(), c.randomState(),
                c.structureTemplateManager(), random, c.seed(), chunk, c.heightAccessor(), c.validBiome()));
        if (cand.isEmpty()) return Optional.empty();
        StructurePiecesBuilder built = cand.get().getPiecesBuilder();
        List<StructurePiece> list = built.build().pieces();
        if (list.isEmpty()) return Optional.empty();
        int top = c.chunkGenerator().getBaseHeight(
                chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(),
                Heightmap.Types.WORLD_SURFACE_WG, c.heightAccessor(), c.randomState());
        int curGround = LevelGroundStructure.groundFloor(list);
        int depthBelowGround = Math.max(0, curGround - built.getBoundingBox().minY());
        int minAllowedGround = c.heightAccessor().getMinBuildHeight() + 1 + depthBelowGround;
        LevelGroundStructure.midway(built, Math.max(top - 1, minAllowedGround));
        return Optional.of(new GenerationStub(cand.get().position(), Either.right(built)));
    }

    private Optional<GenerationStub> tryChunk(GenerationContext c, ChunkPos chunk, Map<Long, int[]> looked, boolean ignoreRoom) {
        if (!hasNearbyShore(c, chunk, looked)) return Optional.empty();
        int seaLevel = c.chunkGenerator().getSeaLevel();
        EnumSet<Rotation> seen = EnumSet.noneOf(Rotation.class);
        for (int attempt = 0; attempt < ROTATION_ATTEMPTS && seen.size() < 4; attempt++) {
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
            random.setLargeFeatureWithSalt(c.seed(), chunk.x, chunk.z, (int) (SALT + attempt));
            Optional<GenerationStub> cand = building.findValidGenerationPoint(new GenerationContext(
                    c.registryAccess(), c.chunkGenerator(), c.biomeSource(), c.randomState(),
                    c.structureTemplateManager(), random, c.seed(), chunk, c.heightAccessor(), c.validBiome()));
            if (cand.isEmpty()) return Optional.empty();
            StructurePiecesBuilder built = cand.get().getPiecesBuilder();
            List<StructurePiece> list = built.build().pieces();
            if (list.isEmpty()) continue;
            Rotation rot = list.getFirst().getRotation();
            if (!seen.add(rot)) continue;
            BoundingBox box = built.getBoundingBox();
            if (!ignoreRoom && room.isPresent() && !room.get().clear(c, box)) continue;
            if (TownQuery.get().touches(c.chunkGenerator(), box) || TownQuery.get().touchesRoad(c.chunkGenerator(), box)) continue;
            if (!fitsShore(c, box, rot, seaLevel, looked)) continue;
            LevelGroundStructure.midway(built, seaLevel - 1);
            return Optional.of(new GenerationStub(cand.get().position(), Either.right(built)));
        }
        return Optional.empty();
    }

    /** Fast 5x5 grid check spanning 64x64 around {@code chunk}: requires at least 1 dry cell and 1 sea-level water cell. */
    private boolean hasNearbyShore(GenerationContext c, ChunkPos chunk, Map<Long, int[]> looked) {
        int seaLevel = c.chunkGenerator().getSeaLevel();
        boolean dry = false;
        boolean wet = false;
        int ox = chunk.getMinBlockX();
        int oz = chunk.getMinBlockZ();
        for (int dx = -24; dx <= 40; dx += 16) {
            for (int dz = -24; dz <= 40; dz += 16) {
                int[] col = column(c, ox + dx, oz + dz, looked);
                int top = col[0];
                int floor = col[1];
                if (floor >= top && top >= seaLevel) dry = true;
                if (floor < top && top == seaLevel) wet = true;
                if (dry && wet) return true;
            }
        }
        return false;
    }

    private boolean fitsShore(GenerationContext c, BoundingBox box, Rotation rot, int seaLevel, Map<Long, int[]> looked) {
        BoundingBox land = landBox(box, rot, landDepth);
        BoundingBox sea = seaBox(box, rot, landDepth);
        if (!checkLand(c, land, seaLevel, looked)) return false;
        return checkSea(c, sea, seaLevel, looked);
    }

    private boolean checkLand(GenerationContext c, BoundingBox land, int seaLevel, Map<Long, int[]> looked) {
        int total = 0;
        int dry = 0;
        for (int x : new int[] {land.minX(), land.maxX()}) {
            for (int z : new int[] {land.minZ(), land.maxZ()}) {
                int[] col = column(c, x, z, looked);
                total++;
                if (col[0] - seaLevel > maxLandSlope) return false;
                if (col[1] >= col[0] && col[0] >= seaLevel) dry++;
            }
        }
        for (int x = land.minX() + STEP; x < land.maxX(); x += STEP) {
            for (int z = land.minZ() + STEP; z < land.maxZ(); z += STEP) {
                int[] col = column(c, x, z, looked);
                total++;
                if (col[0] - seaLevel > maxLandSlope) return false;
                if (col[1] >= col[0] && col[0] >= seaLevel) dry++;
            }
        }
        return total > 0 && dry >= (int) Math.ceil(minLandShare * total);
    }

    private boolean checkSea(GenerationContext c, BoundingBox sea, int seaLevel, Map<Long, int[]> looked) {
        int total = 0;
        int wet = 0;
        for (int x : new int[] {sea.minX(), sea.maxX()}) {
            for (int z : new int[] {sea.minZ(), sea.maxZ()}) {
                int[] col = column(c, x, z, looked);
                total++;
                if (col[0] > seaLevel + 3) return false;
                if (col[1] < col[0] && col[0] == seaLevel) wet++;
            }
        }
        for (int x = sea.minX() + STEP; x < sea.maxX(); x += STEP) {
            for (int z = sea.minZ() + STEP; z < sea.maxZ(); z += STEP) {
                int[] col = column(c, x, z, looked);
                total++;
                if (col[0] > seaLevel + 3) return false;
                if (col[1] < col[0] && col[0] == seaLevel) wet++;
            }
        }
        return total > 0 && wet >= (int) Math.ceil(minSeaShare * total);
    }

    private static int[] column(GenerationContext context, int x, int z, Map<Long, int[]> looked) {
        return looked.computeIfAbsent(ChunkPos.asLong(x, z), k -> {
            ChunkGenerator land = context.chunkGenerator();
            int top = land.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
            int floor = land.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
            return new int[] {top, floor};
        });
    }

    @Override
    public BoundingBox adjustBoundingBox(BoundingBox box) {
        return box.inflatedBy(6);
    }

    @Override
    public void afterPlace(
            WorldGenLevel level,
            StructureManager structures,
            ChunkGenerator generator,
            RandomSource random,
            BoundingBox chunk,
            ChunkPos chunkPos,
            PiecesContainer pieces) {
        if (pieces.isEmpty()) return;
        BoundingBox box = pieces.calculateBoundingBox();
        if (generator instanceof FlatLevelSource) {
            carveFlatHarborBasin(level, chunk, box, pieces);
        }
        int x0 = Math.max(chunk.minX(), box.minX());
        int x1 = Math.min(chunk.maxX(), box.maxX());
        int z0 = Math.max(chunk.minZ(), box.minZ());
        int z1 = Math.min(chunk.maxZ(), box.maxZ());
        int baseY = box.minY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                BlockState bottom = level.getBlockState(pos.set(x, baseY, z));
                if (bottom.isAir() || !bottom.getFluidState().isEmpty()) continue;
                BlockState fill = foundationFor(bottom);
                if (fill == null) continue;
                for (int d = 1; d <= MAX_FOUNDATION_DEPTH; d++) {
                    int y = baseY - d;
                    if (y <= level.getMinBuildHeight()) break;
                    BlockState cur = level.getBlockState(pos.set(x, y, z));
                    if (!canReplaceFoundation(cur)) break;
                    level.setBlock(pos, fill, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** Carves a recessed harbor water basin in {@code seaBox} on Superflat previews so boats and pilings sit in water. */
    private void carveFlatHarborBasin(WorldGenLevel level, BoundingBox chunk, BoundingBox box, PiecesContainer pieces) {
        int waterTop = LevelGroundStructure.groundFloor(pieces.pieces());
        int waterBottom = Math.max(box.minY() + 1, level.getMinBuildHeight() + 1);
        if (waterTop < waterBottom) return;
        BoundingBox sea = seaBox(box, pieces.pieces().getFirst().getRotation(), landDepth);
        int x0 = Math.max(chunk.minX(), sea.minX());
        int x1 = Math.min(chunk.maxX(), sea.maxX());
        int z0 = Math.max(chunk.minZ(), sea.minZ());
        int z1 = Math.min(chunk.maxZ(), sea.maxZ());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (level.getBlockState(pos.set(x, waterTop, z)).is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)) {
                    for (int dy = 1; dy <= 2; dy++) {
                        BlockState above = level.getBlockState(pos.set(x, waterTop + dy, z));
                        if (!above.isAir() && (above.canBeReplaced() || above.getBlock() instanceof BushBlock)) {
                            level.setBlock(pos, air, Block.UPDATE_CLIENTS);
                        }
                    }
                }
                for (int y = waterTop; y >= waterBottom; y--) {
                    if (level.getBlockState(pos.set(x, y, z)).is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)) {
                        level.setBlock(pos, water, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static @Nullable BlockState foundationFor(BlockState bottom) {
        if (bottom.is(CoastalBlocks.PIER_PILING.get())) return bottom;
        if (bottom.is(CoastalBlocks.QUAY_CONCRETE.get())) return bottom;
        if (bottom.is(Blocks.STONE_BRICKS) || bottom.is(Blocks.COBBLESTONE)) {
            return bottom;
        }
        return null;
    }

    private static boolean canReplaceFoundation(BlockState state) {
        return state.isAir() || !state.getFluidState().isEmpty() || state.canBeReplaced() || state.getBlock() instanceof BushBlock;
    }

    @Override
    public StructureType<?> type() {
        return LevelGroundStructure.COASTAL_TYPE.get();
    }
}
