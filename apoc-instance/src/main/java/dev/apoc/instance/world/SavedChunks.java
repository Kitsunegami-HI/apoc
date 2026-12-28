package dev.apoc.instance.world;

import dev.apoc.instance.mixin.ChunkMapAccess;
import dev.apoc.instance.mixin.EntityManagerAccess;
import dev.apoc.instance.mixin.EntityStorageAccess;
import dev.apoc.instance.mixin.SectionStorageAccess;
import dev.apoc.instance.mixin.ServerLevelAccess;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;

/**
 * Takes chunks out of a level's save: the blocks, the entities and the points of interest, which are three sets of files.
 * Only a chunk that is wholly out of memory ({@link #held}) may be: one still on its way out would come back as it was,
 * or be written again. On the server's thread.
 */
public final class SavedChunks {
    private final ChunkMap chunks;
    private final PersistentEntitySectionManager<Entity> entities;
    private final SimpleRegionStorage entityFiles, poiFiles;

    public SavedChunks(ServerLevel level) {
        chunks = level.getChunkSource().chunkMap;
        entities = ((ServerLevelAccess) level).apoc_instance$entities();
        entityFiles = ((EntityStorageAccess) ((EntityManagerAccess) entities).apoc_instance$storage()).apoc_instance$files();
        poiFiles = ((SectionStorageAccess) level.getPoiManager()).apoc_instance$files();
    }

    /**
     * Whether anything of the chunk is in memory still, or on its way in or out.
     *
     * <p>Where nothing but its entities is, they are told to go. Vanilla does that as the chunk goes; but of a chunk that is
     * let go of in the very tick it is ready ({@code ChunkHolder.scheduleFullChunkPromotion}: somebody came and left at
     * once) they hear that it is there after they have heard that it is gone, and would stay for good.
     */
    public boolean held(ChunkPos pos) {
        long key = pos.toLong();
        ChunkMapAccess map = (ChunkMapAccess) chunks;
        if (map.apoc_instance$held().containsKey(key) || chunks.getVisibleChunkIfPresent(key) != null || map.apoc_instance$leaving().containsKey(key)) return true;
        if (!((EntityManagerAccess) entities).apoc_instance$chunks().containsKey(key)) return false;
        entities.updateChunkStatus(pos, Visibility.HIDDEN);
        return true;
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
