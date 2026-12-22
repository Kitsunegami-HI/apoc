package dev.apoc.raid.renewal;

import net.minecraft.world.level.chunk.LevelChunk;

/** What every {@link LevelChunk} is besides: whether what changes in it is to be noted. Never so on clients. */
public interface RenewedChunk {
    boolean apoc_raid$renewed();

    void apoc_raid$setRenewed(boolean renewed);
}
