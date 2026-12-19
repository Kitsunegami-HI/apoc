package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.trade.ApocTrade;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-companion's {@link CompanionQuery} (lib 1.24.0) as trade's GameTests need it, provided when apoc-companion is not
 * there: an entity {@link #own}ed by a player is his companion (a sheep stands in for her); one {@link #countDead counted
 * dead} lies in the infirmary for her revival fee (lib 1.34.0). Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestCompanions implements CompanionQuery {
    private static final Map<Entity, UUID> OWNERS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final java.util.Set<UUID> DEAD = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private TestCompanions() {}

    /** Not beside the mods whose GameTests stand in for apoc-companion themselves (a dev run with one of them). */
    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        for (String other : new String[] {"apoc_companion", "apoc_medical", "apoc_mobs", "apoc_raid", "apoc_ark"}) {
            if (ModList.get().isLoaded(other)) return;
        }
        ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocTrade.MODID);
    }

    /** {@code companion} is {@code owner}'s from now on. */
    public static void own(Entity companion, UUID owner) {
        OWNERS.put(companion, owner);
    }

    /** {@code companion} counts as dead (in the infirmary for her fee), or not. */
    static void countDead(Entity companion, boolean dead) {
        if (dead) DEAD.add(companion.getUUID());
        else DEAD.remove(companion.getUUID());
    }

    @Override
    public boolean countedDead(UUID companion) {
        return DEAD.contains(companion);
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        synchronized (OWNERS) {
            return OWNERS.entrySet().stream().filter(e -> e.getValue().equals(player)).map(e -> e.getKey().getUUID()).toList();
        }
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return OWNERS.get(entity);
    }
}
