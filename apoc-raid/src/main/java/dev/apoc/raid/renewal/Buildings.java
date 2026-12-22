package dev.apoc.raid.renewal;

import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.raid.ApocRaid;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * raid's {@link BuildingQuery}: the structures the world was made with. A place is in one if it is in a piece of it, and
 * its time is told in the middle of the chunk it started in. Those of a tag are renewed.
 */
public final class Buildings implements BuildingQuery {
    /** The structures that are put back as they were built with each refresh of the map ({@link Renewals}). */
    public static final TagKey<Structure> RENEWED = TagKey.create(Registries.STRUCTURE, ApocRaid.id("renewed"));

    private final TagKey<Structure> renewed;

    public Buildings(TagKey<Structure> renewed) {
        this.renewed = renewed;
    }

    @Override
    public Optional<Building> at(ServerLevel level, BlockPos pos) {
        StructureManager structures = level.structureManager();
        Optional<Building> found = Optional.empty();
        for (StructureStart start : structures.startsForStructure(new ChunkPos(pos), structure -> true)) {
            if (!structures.structureHasPieceAt(pos, start)) continue;
            Building building = building(level, start);
            if (building.renewed()) return Optional.of(building);
            if (found.isEmpty()) found = Optional.of(building);
        }
        return found;
    }

    private Building building(ServerLevel level, StructureStart start) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        BlockPos home = start.getChunkPos().getMiddleBlockPosition(0);
        return new Building(registry.getKey(start.getStructure()), home, home.asLong(), registry.wrapAsHolder(start.getStructure()).is(renewed));
    }

    /** By the structures the chunk notes as reaching into it. */
    @Override
    public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return chunk.getAllReferences().entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(Map.Entry::getKey)
                .anyMatch(structure -> registry.wrapAsHolder(structure).is(renewed));
    }
}
