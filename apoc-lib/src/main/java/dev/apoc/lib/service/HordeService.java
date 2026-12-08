package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Hordes as one object each (a few real infected near players, proxies and silhouettes further out). Provided by
 * apoc-mobs. Without it no horde is ever started, and the caller (apoc-raid's director) adds its waves itself.
 */
public interface HordeService {
    /**
     * Asks for a horde heading for {@code request.target()}.
     *
     * @return the horde's id, or empty if none was started
     */
    Optional<UUID> request(ServerLevel level, Request request);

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
