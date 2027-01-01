package dev.apoc.instance.blueprint;

import com.mojang.math.OctahedralGroup;
import dev.apoc.instance.DeployPoints;
import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.mixin.PoolElementAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.ListPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * A building put together and placed on a {@link Canvas}: its pieces joined by their jigsaws from its start pool on, as the
 * world's buildings are, always the same way and never turned. Its lowest corner is at x 0, z 0, and its foot at
 * {@value #FOOT}, or lower if it would not fit under the top of the world.
 *
 * @param foot the height of its lowest blocks
 */
public record Drawing(Canvas canvas, int wide, int high, int deep, int foot, List<Marker> markers) {
    /** Over the height (63) below which vanilla draws the sky under the horizon black. */
    public static final int FOOT = 64;
    /** How many joints from the start a piece may be, and how far from it, in blocks: more than any building needs. */
    private static final int DEPTH = 256, REACH = 2048;

    /** apoc-raid's block that is a way out: one stands on it. */
    private static final ResourceLocation EXTRACTION = ResourceLocation.fromNamespaceAndPath("apoc_raid", "extraction_marker");

    /** What stops a building from being drawn, said to whoever asked for it. */
    public static final class Unfit extends RuntimeException {
        Unfit(String message) {
            super(message);
        }
    }

    /**
     * To be called once, before any building is read or chunk is made. Vanilla fills the tables of how a jigsaw turns the first
     * time each is asked for, and shows them to other threads half filled: of two buildings read at once as the server
     * started, one now and then found no direction there and could not be put up.
     */
    public static void fillTables() {
        for (OctahedralGroup turn : OctahedralGroup.values()) turn.rotate(Direction.UP);
    }

    /**
     * {@code kind}'s building, and in it what its data has stand at its markers: the posts of its deploy points, and under
     * whoever stands where one extracts apoc-raid's marker, if that is there. On any thread, as the other.
     */
    public static Drawing of(ServerLevel level, InstanceKind kind) {
        Drawing drawing = of(level, kind.building());
        Optional<Block> extraction = BuiltInRegistries.BLOCK.getOptional(EXTRACTION);
        for (Marker marker : drawing.markers) {
            BlockPos at = marker.pos().above(drawing.foot);
            if (kind.deployPoints().stream().anyMatch(point -> point.at().equals(marker.name()))) {
                Direction facing = marker.facing() == null ? Direction.NORTH : marker.facing();
                drawing.canvas.setBlock(at, DeployPoints.BLOCK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing), Block.UPDATE_CLIENTS);
            }
            if (extraction.isPresent() && marker.pos().getY() > 0 && kind.extracts().contains(marker.name())) {
                drawing.canvas.setBlock(at.below(), extraction.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return drawing;
    }

    /** Reads the templates and places them. On any thread; takes some tenths of a second for a big building. */
    public static Drawing of(ServerLevel level, ResourceKey<StructureTemplatePool> pool) {
        Holder<StructureTemplatePool> start = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).getHolder(pool)
                .orElseThrow(() -> new Unfit("there is no template pool " + pool.location()));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(), notTurned(), 0, ChunkPos.ZERO,
                LevelHeightAccessor.create(FOOT - REACH, 2 * REACH), biome -> true);
        List<PoolElementStructurePiece> pieces = JigsawPlacement.addPieces(context, start, Optional.empty(), DEPTH, new BlockPos(0, FOOT, 0), false, Optional.empty(), REACH,
                        PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.IGNORE_WATERLOGGING).stream()
                .flatMap(stub -> stub.getPiecesBuilder().build().pieces().stream()).map(PoolElementStructurePiece.class::cast).toList();
        BoundingBox box = BoundingBox.encapsulatingBoxes(pieces.stream().map(PoolElementStructurePiece::getBoundingBox).toList())
                .orElseThrow(() -> new Unfit("the template pool " + pool.location() + " places nothing"));
        int height = level.getHeight();
        if (box.getYSpan() > height) throw new Unfit(box.getYSpan() + " blocks high; there is room for " + height);
        int foot = Math.min(FOOT, level.getMaxBuildHeight() - box.getYSpan());

        Canvas canvas = new Canvas(level, biome(level));
        List<Marker> markers = new ArrayList<>();
        BoundingBox all = BoundingBox.infinite();
        for (PoolElementStructurePiece piece : pieces) {
            piece.move(-box.minX(), foot - box.minY(), -box.minZ());
            piece.place(canvas, level.structureManager(), generator, RandomSource.create(piece.getPosition().asLong()), all, piece.getPosition(), false);
            mark(level, piece.getElement(), piece.getPosition(), piece.getRotation(), foot, markers);
        }
        return new Drawing(canvas, box.getXSpan(), box.getYSpan(), box.getZSpan(), foot, List.copyOf(markers));
    }

    /** The random numbers that put a building together: the first ones by which vanilla does not turn it. */
    private static WorldgenRandom notTurned() {
        for (long seed = 0; ; seed++) if (Rotation.getRandom(new WorldgenRandom(new LegacyRandomSource(seed))) == Rotation.NONE) return new WorldgenRandom(new LegacyRandomSource(seed));
    }

    private static Holder<Biome> biome(ServerLevel level) {
        return level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().iterator().next();
    }

    private static void mark(ServerLevel level, StructurePoolElement element, BlockPos at, Rotation turned, int foot, List<Marker> markers) {
        if (element instanceof ListPoolElement list) for (StructurePoolElement one : ((PoolElementAccess) list).apoc_instance$elements()) mark(level, one, at, turned, foot, markers);
        if (!(element instanceof SinglePoolElement single)) return;
        for (StructureTemplate.StructureBlockInfo info : single.getDataMarkers(level.getStructureManager(), at, turned, true)) {
            if (info.nbt() != null) markers.add(Marker.read(info.nbt().getString("metadata"), info.pos().below(foot), turned));
        }
    }
}
