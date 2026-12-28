package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * A template set in the land, as a piece of a place: turned, with the processors that go with it, its blocks as they are
 * drawn. Where it has the game's grass or dirt it is the look's own ground that comes, also where a roof is over it; and what
 * hangs over a gap under its ground is filled.
 */
public final class TemplatePart extends TemplateStructurePiece {
    /** A gap under it deeper than this is filled no further. */
    private static final int DEEP = 32;

    private final Optional<Holder<StructureProcessorList>> processors;
    private final int ground;
    private final boolean sunk;
    private final BlockPos middle;
    /** What the land is in the middle of the place; null until somebody asks. */
    private Optional<Look> land;

    /**
     * @param corner the north-western lowest corner of what it takes, turned as it is
     * @param ground the highest that its ground lies: what is solid up to there gets ground under it
     * @param sunk   whether it lies deeper than it was drawn: what is air in it is left as the land where that is over it
     * @param middle that of all the place: by the land there the plan chose it
     */
    public TemplatePart(StructureTemplateManager templates, ResourceLocation id, Optional<Holder<StructureProcessorList>> processors, Rotation turn, BlockPos corner, int ground, boolean sunk, BlockPos middle) {
        super(ApocLand.TEMPLATE_PART.get(), 0, templates, id, id.toString(), settings(processors, turn), templates.getOrCreate(id).getZeroPositionWithTransform(corner, Mirror.NONE, turn));
        this.processors = processors;
        this.ground = ground;
        this.sunk = sunk;
        this.middle = middle;
        placeSettings.addProcessor(new Settled());
    }

    public TemplatePart(StructurePieceSerializationContext context, CompoundTag tag) {
        super(ApocLand.TEMPLATE_PART.get(), tag, context.structureTemplateManager(), id -> settings(processors(context, tag), Rotation.valueOf(tag.getString("Turn"))));
        this.processors = processors(context, tag);
        this.ground = tag.getInt("Ground");
        this.sunk = tag.getBoolean("Sunk");
        this.middle = BlockPos.of(tag.getLong("Middle"));
        placeSettings.addProcessor(new Settled());
    }

    private static Optional<Holder<StructureProcessorList>> processors(StructurePieceSerializationContext context, CompoundTag tag) {
        return !tag.contains("Processors") ? Optional.empty() : context.registryAccess().registryOrThrow(Registries.PROCESSOR_LIST).getHolder(ResourceLocation.parse(tag.getString("Processors"))).map(h -> h);
    }

    /**
     * Its shapes are known: else the game would look round for each block once more, and set our water running. And what stood in the ground, a flooded cave, is not handed on to
     * whatever of ours can hold water: it would run through the houses. What is to stand in water says so in its template.
     */
    private static StructurePlaceSettings settings(Optional<Holder<StructureProcessorList>> processors, Rotation turn) {
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turn).setKnownShape(true).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        processors.ifPresent(list -> list.value().list().forEach(settings::addProcessor));
        return settings;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString("Turn", placeSettings.getRotation().name());
        processors.flatMap(Holder::unwrapKey).map(ResourceKey::location).ifPresent(id -> tag.putString("Processors", id.toString()));
        tag.putInt("Ground", ground);
        tag.putBoolean("Sunk", sunk);
        tag.putLong("Middle", middle.asLong());
    }

    /** One chunk at a time: which that is is kept in the piece itself. */
    @Override
    public synchronized void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, BlockPos pivot) {
        super.postProcess(level, structures, generator, random, chunk, at, pivot);
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Block block : new Block[] {Blocks.GRASS_BLOCK, Blocks.DIRT}) for (StructureBlockInfo its : template.filterBlocks(templatePosition, placeSettings, block)) {
            if (!level.getBlockState(its.pos()).is(block)) continue;
            Look look = look(level, looks, its.pos());
            if (look == null) continue;
            if (block == Blocks.DIRT) level.setBlock(its.pos(), look.ground().under(), Block.UPDATE_CLIENTS);
            else GroundFeature.yard(level, look.ground(), p, its.pos().getX(), its.pos().getY(), its.pos().getZ());
        }
    }

    /** What the land is there; or in the middle of the place, where land that is not ours reaches in. There by the biome alone: with the tongues in which one land goes over into the next that may be none of ours either. */
    private Look look(LevelReader level, Look.Here looks, BlockPos at) {
        Look there = looks.at(at.getX(), at.getY(), at.getZ());
        if (there != null) return there;
        if (land == null) {
            Holder<Biome> biome = level.getUncachedNoiseBiome(QuartPos.fromBlock(middle.getX()), QuartPos.fromBlock(level.getMaxBuildHeight() - 1), QuartPos.fromBlock(middle.getZ()));
            land = Look.lands(level.registryAccess().registryOrThrow(Look.KEY)).filter(l -> l.biomes().contains(biome)).findFirst();
        }
        return land.orElse(null);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox chunk) {}

    /** Last of its processors: sees what is to be put down before it is. */
    private final class Settled extends StructureProcessor {
        @Override
        public StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pivot, StructureBlockInfo drawn, StructureBlockInfo its, StructurePlaceSettings settings) {
            BoundingBox chunk = settings.getBoundingBox();
            return sunk && its.state().isAir() && chunk != null && chunk.isInside(its.pos()) && its.pos().getY() < level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, its.pos().getX(), its.pos().getZ()) ? null : its;
        }

        @Override
        public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pivot, List<StructureBlockInfo> drawn, List<StructureBlockInfo> all, StructurePlaceSettings settings) {
            BoundingBox chunk = settings.getBoundingBox();
            if (chunk == null) return all;
            Map<Long, StructureBlockInfo> lowest = new HashMap<>();
            for (StructureBlockInfo its : all) if (chunk.isInside(its.pos())) lowest.merge(ChunkPos.asLong(its.pos().getX(), its.pos().getZ()), its, (a, b) -> a.pos().getY() <= b.pos().getY() ? a : b);
            Look.Here looks = new Look.Here((WorldGenLevel) level);
            for (StructureBlockInfo its : lowest.values()) if (its.pos().getY() <= ground && its.state().isCollisionShapeFullBlock(level, its.pos())) fill(level, looks, its.pos());
            return all;
        }

        private void fill(ServerLevelAccessor level, Look.Here looks, BlockPos from) {
            BlockState fill = null;
            BlockPos.MutableBlockPos at = from.mutable();
            for (int down = 1; down <= DEEP; down++) {
                BlockState there = level.getBlockState(at.setY(from.getY() - down));
                if (there.blocksMotion() || level.isOutsideBuildHeight(at)) return;
                if (fill == null) fill = Optional.ofNullable(look(level, looks, from)).map(l -> l.ground().under()).orElse(Blocks.DIRT.defaultBlockState());
                level.setBlock(at, fill, Block.UPDATE_CLIENTS);
            }
        }

        @Override
        protected StructureProcessorType<?> getType() {
            return StructureProcessorType.NOP;
        }
    }
}
