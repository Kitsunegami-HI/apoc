package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;

/**
 * Where players' corpses lie: those still there, not emptied and not gone (their time up, destroyed). Provided by
 * apoc-raid, which makes them ({@code CorpseEvent}); apoc-ark's chart shows them. Without a provider there are none.
 * Server side. Lib 1.14.0.
 */
public interface CorpseQuery {
    /**
     * Every player's corpse still lying anywhere, where it was last seen: a corpse in a chunk that is not loaded is taken
     * to be where it lay when it was.
     */
    List<Corpse> lying(MinecraftServer server);

    /**
     * @param corpse    the corpse's entity id, as {@code CorpseEvent} gives it
     * @param owner     whose corpse it is
     * @param ownerName their name, as it was when they died
     * @param pos       where it lies
     */
    record Corpse(UUID corpse, UUID owner, String ownerName, GlobalPos pos) {}

    CorpseQuery ABSENT = server -> List.of();
    ServiceKey<CorpseQuery> KEY = new ServiceKey<>(ApocLib.id("corpse_query"), CorpseQuery.class, ABSENT);

    static CorpseQuery get() {
        return ApocServices.get(KEY);
    }
}
