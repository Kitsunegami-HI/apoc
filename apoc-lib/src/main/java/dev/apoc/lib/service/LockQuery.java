package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Which locks keep a place from the outside: what is behind one is better worth getting at. Provided by apoc-facility,
 * whose doors, keys and keycards they are; without it nothing is locked. Asked on the server thread. Lib 1.10.0.
 */
public interface LockQuery {
    /**
     * The categories of the locks that shut {@code pos} in ({@code apoc_facility:military_armory}), those of a
     * building's doors whether they stand open now or not; none where one can get without a key or a keycard, if only
     * by breaking a wall.
     */
    Set<ResourceLocation> locksRound(ServerLevel level, BlockPos pos);

    LockQuery ABSENT = (level, pos) -> Set.of();
    ServiceKey<LockQuery> KEY = new ServiceKey<>(ApocLib.id("lock_query"), LockQuery.class, ABSENT);

    /** Whoever provides it. */
    static LockQuery get() {
        return ApocServices.get(KEY);
    }
}
