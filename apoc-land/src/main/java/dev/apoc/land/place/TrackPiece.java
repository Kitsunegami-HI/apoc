package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Banks;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Growth;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Patches;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Some blocks of one of a place's ways ({@link Track}): the land there is made level across it and to meet it at its sides, and
 * then it is laid, with stairs where it climbs and what stands beside it. Where it runs is the plan's to say; here is only which it is.
 */
public final class TrackPiece extends StructurePiece {
    private final ResourceLocation place;
    private final int way, piece;

    TrackPiece(ResourceLocation place, int way, int piece, BoundingBox box) {
        super(ApocLand.TRACK_PIECE.get(), 0, box);
        this.place = place;
        this.way = way;
        this.piece = piece;
    }

    public TrackPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(ApocLand.TRACK_PIECE.get(), tag);
        this.place = ResourceLocation.parse(tag.getString("Place"));
        this.way = tag.getInt("Way");
        this.piece = tag.getInt("Piece");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("Place", place.toString());
        tag.putInt("Way", way);
        tag.putInt("Piece", piece);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, BlockPos pivot) {
        for (Plan.Placed placed : Plan.of(level.getLevel()).near(boundingBox, 0)) {
            if (!placed.id().equals(place) || placed.allWays().size() <= way) continue;
            Track.Walked its = placed.allWays().get(way);
            if (its.boxes().size() > piece && its.boxes().get(piece).equals(boundingBox)) lay(level, placed.contour(), its, placed.dice(), chunk);
        }
    }

    private void lay(WorldGenLevel level, Contour contour, Track.Walked its, long dice, BoundingBox chunk) {
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), boundingBox.minX()); x <= Math.min(chunk.maxX(), boundingBox.maxX()); x++) for (int z = Math.max(chunk.minZ(), boundingBox.minZ()); z <= Math.min(chunk.maxZ(), boundingBox.maxZ()); z++) {
            if (contour.rims().holds(x, z) || its.piece(x, z) != piece) continue;
            int top = GroundFeature.top(level, x, z), to = contour.top(x, z, top);
            if (!level.getFluidState(at.set(x, top + 1, z)).isEmpty()) continue;
            if (to != top) Shaping.meet(level, looks, at, x, z, top, to);
            BlockState on = contour.on(x, z), step = its.way().steps().isPresent() ? step(its, its.way().steps().get(), x, z) : null;
            if (on == null && step == null) continue;
            level.setBlock(at.set(x, to, z), on != null ? on : its.way().across().getFirst().block().orElse(level.getBlockState(at)), Block.UPDATE_CLIENTS);
            if (step != null) level.setBlock(at.set(x, to + 1, z), step, Block.UPDATE_CLIENTS);
        }
        for (Track.Stop stop : its.stops()) {
            if (stop.along() / Track.PIECE != piece || !chunk.isInside(at.set(stop.x(), chunk.minY(), stop.z()))) continue;
            long roll = Patches.dice(dice, stop.x(), 109, stop.z());
            Map<String, String> more = new HashMap<>(Map.of("facing", stop.faces().getSerializedName()));
            stop.what().count().forEach((property, values) -> more.put(property, values.get(stop.n())));
            Growth.pick(stop.what().things(), Patches.roll(roll, 0)).place(level, new BlockPos(stop.x(), contour.top(stop.x(), stop.z(), GroundFeature.top(level, stop.x(), stop.z())) + 1, stop.z()), roll >>> 12, more);
        }
    }

    /** The stairs before the next step up of the way itself; null where it is level. */
    private static BlockState step(Track.Walked its, BlockState stairs, int x, int z) {
        int y = its.height(x, z, 0);
        if (y == Contour.NONE) return null;
        int[][] top = new int[3][3];
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int beside = its.height(x + dx, z + dz, 0);
            top[dx + 1][dz + 1] = beside == Contour.NONE ? y : beside;
        }
        return Banks.at(top, 1, 1, x, z).map(b -> b.stairs(stairs)).orElse(null);
    }
}
