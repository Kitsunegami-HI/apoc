package dev.apoc.companion.recruit;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * apoc-companion's answer to {@link CompanionQuery} (lib 1.24.0): the world's {@link Hires}, and each companion's own owner;
 * whether she is on duty (1.25.0), and whether she counts as dead (1.34.0), from the hires too.
 */
public final class CompanionQueries implements CompanionQuery {
    public static final CompanionQueries INSTANCE = new CompanionQueries();

    private CompanionQueries() {}

    @Override
    public List<UUID> companionsOf(UUID player) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? List.of() : Hires.of(server).companionsOf(player);
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return entity instanceof CompanionEntity companion ? companion.getOwnerUUID() : null;
    }

    /** Her owner's switch on the integrated screen (lib 1.25.0); one nobody has taken on is on duty. */
    @Override
    public boolean onDuty(UUID companion) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null || Hires.of(server).onDuty(companion);
    }

    /** In the infirmary for her revival fee ({@link Plight#INFIRMARY}, lib 1.34.0); not while she waits to be rescued, nor resting. */
    @Override
    public boolean countedDead(UUID companion) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null && Hires.of(server).plight(companion) == Plight.INFIRMARY;
    }
}
