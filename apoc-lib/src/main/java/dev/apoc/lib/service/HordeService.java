package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Hordes as one object each (a few real infected near players, proxies and silhouettes further out). Provided by
 * apoc-mobs. Without it no horde is ever started, and the caller (apoc-raid's director) adds its waves itself.
 *
 * <p>What an implementation must keep to (decision 37; lib 1.2.0, contract request #110):
 * <ol>
 *   <li>Hordes do nothing in unloaded chunks; nothing is simulated offline.</li>
 *   <li>Hordes head for people, never for a camp or a place as such: with no player near their target they do not go
 *       on to attack it.</li>
 *   <li>With no player within 64 blocks, hordes and the infected break no blocks (camp chunks are often kept loaded
 *       while nobody is there).</li>
 * </ol>
 */
public interface HordeService {
    /**
     * Asks for a horde heading for {@code request.target()}.
     *
     * @return the horde's id, or empty if none was started
     */
    Optional<UUID> request(ServerLevel level, Request request);

    /**
     * As {@link #request(ServerLevel, Request)}, but the horde follows {@code players}: it heads for them, and breaks up
     * once none of them is within 128 blocks (extracted, logged out, dead or in another dimension). Lib 1.2.0.
     *
     * @return the horde's id, or empty if none was started
     */
    default Optional<UUID> request(ServerLevel level, Request request, Collection<UUID> players) {
        return request(level, request);
    }

    /**
     * Calls a horde back: whatever of it is not fighting someone withdraws. Lib 1.2.0.
     *
     * @return whether the horde is still there afterwards
     */
    default boolean dismiss(ServerLevel level, UUID horde) {
        return false;
    }

    /**
     * @param target  where the horde heads
     * @param size    how many bodies in all, real and proxied
     * @param tier    1–5, as the region's tier
     * @param profile which horde make-up to draw from (data in apoc-mobs), if not the default for the place
     * @param cause   who asks, for logs and data conditions (such as {@code apoc_raid:surge})
     */
    record Request(BlockPos target, int size, int tier, Optional<ResourceLocation> profile, ResourceLocation cause) {}

    HordeService ABSENT = (level, request) -> Optional.empty();
    ServiceKey<HordeService> KEY = new ServiceKey<>(ApocLib.id("horde"), HordeService.class, ABSENT);

    static HordeService get() {
        return ApocServices.get(KEY);
    }
}
