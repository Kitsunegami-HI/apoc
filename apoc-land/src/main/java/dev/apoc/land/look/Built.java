package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * What is built on and round a chunk's land, or will be: no tree is to stand in it or to reach into its rooms. The world's
 * structures are known before any of them is there, and so are the towns; anything else is seen once it stands.
 */
final class Built {
    /** What nature has on top of the land. A column with anything else on top has something built on it. */
    private static final TagKey<Block> NATURAL = TagKey.create(Registries.BLOCK, ApocLand.id("natural"));

    private final WorldGenLevel level;
    private final List<BoundingBox> pieces = new ArrayList<>();
    private final Map<ChunkPos, Boolean> towns = new HashMap<>();

    Built(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        if (!(level instanceof WorldGenRegion region)) return;
        ChunkPos.rangeClosed(chunk, 1).forEach(c -> {
            if (!region.hasChunk(c.x, c.z)) return;
            region.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences().forEach((structure, starts) -> {
                if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return;
                for (long packed : starts) {
                    ChunkPos from = new ChunkPos(packed);
                    // One that begins still further off is seen once it stands.
                    if (!region.hasChunk(from.x, from.z)) continue;
                    StructureStart start = region.getChunk(from.x, from.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
                    if (start == null || !start.isValid()) continue;
                    for (StructurePiece piece : start.getPieces()) if (!pieces.contains(piece.getBoundingBox())) pieces.add(piece.getBoundingBox());
                }
            });
        });
    }

    boolean town(ChunkPos chunk) {
        return towns.computeIfAbsent(chunk, c -> TownQuery.get().isTown(level.getLevel(), c));
    }

    /** Whether {@code at} is within a structure, yard and all. */
    boolean holds(BlockPos at) {
        for (BoundingBox piece : pieces) if (piece.isInside(at)) return true;
        return false;
    }

    /** Whether there is no room for something {@code high} blocks high at {@code foot} that reaches so far each way. */
    boolean near(BlockPos foot, int high, int reach) {
        BoundingBox its = new BoundingBox(foot.getX() - reach, foot.getY(), foot.getZ() - reach, foot.getX() + reach, foot.getY() + high, foot.getZ() + reach);
        for (BoundingBox piece : pieces) if (piece.intersects(its)) return true;
        for (int x = its.minX() >> 4; x <= its.maxX() >> 4; x++) for (int z = its.minZ() >> 4; z <= its.maxZ() >> 4; z++)
            if (town(new ChunkPos(x, z))) return true;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = its.minX(); x <= its.maxX(); x++) for (int z = its.minZ(); z <= its.maxZ(); z++)
            if (!level.getBlockState(at.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z)).is(NATURAL)) return true;
        return false;
    }
}
