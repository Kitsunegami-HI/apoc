package dev.apoc.instance.world;

import dev.apoc.instance.mixin.ChunkMapAccess;
import dev.apoc.instance.mixin.EntityManagerAccess;
import dev.apoc.instance.mixin.EntityStorageAccess;
import dev.apoc.instance.mixin.SectionStorageAccess;
import dev.apoc.instance.mixin.ServerLevelAccess;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;

/**
 * Takes chunks out of a level's save: the blocks, the entities and the points of interest, which are three sets of files.
 * Only a chunk that is wholly out of memory ({@link #held}) may be: one still on its way out would come back as it was,
 * or be written again. On the server's thread.
 */
public final class SavedChunks {
    private final ChunkMap chunks;
    private final EntityManagerAccess entities;
    private final SimpleRegionStorage entityFiles, poiFiles;

    public SavedChunks(ServerLevel level) {
        chunks = level.getChunkSource().chunkMap;
        entities = (EntityManagerAccess) ((ServerLevelAccess) level).apoc_instance$entities();
        entityFiles = ((EntityStorageAccess) entities.apoc_instance$storage()).apoc_instance$files();
        poiFiles = ((SectionStorageAccess) level.getPoiManager()).apoc_instance$files();
    }

    /** Whether anything of the chunk is in memory still, or on its way in or out. */
    public boolean held(ChunkPos pos) {
        long key = pos.toLong();
        ChunkMapAccess map = (ChunkMapAccess) chunks;
        return map.apoc_instance$held().containsKey(key) || chunks.getVisibleChunkIfPresent(key) != null || map.apoc_instance$leaving().containsKey(key)
                || entities.apoc_instance$chunks().containsKey(key);
    }

    /** Strikes the chunk out; done once it is on disk. */
    public CompletableFuture<Void> strike(ChunkPos pos) {
        return CompletableFuture.allOf(chunks.write(pos, null), entityFiles.write(pos, null), poiFiles.write(pos, null));
    }

    /** Whether the save has anything of the chunk. */
    public CompletableFuture<Boolean> saved(ChunkPos pos) {
        return chunks.read(pos).thenCombine(entityFiles.read(pos), (a, b) -> a.isPresent() || b.isPresent())
                .thenCombine(poiFiles.read(pos), (a, b) -> a || b.isPresent());
    }
}
