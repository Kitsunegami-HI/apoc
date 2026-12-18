package dev.apoc.medical.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.medical.ApocMedical;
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
 * apoc-companion's {@link CompanionQuery} (lib 1.24.0) as medical's GameTests need it, provided when apoc-companion is not
 * there: an entity {@link #own}ed by a player is his companion (a sheep stands in for her). Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocMedical.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestCompanions implements CompanionQuery {
    private static final Map<Entity, UUID> OWNERS = Collections.synchronizedMap(new WeakHashMap<>());

    private TestCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocMedical.MODID);
    }

    /** {@code companion} is {@code owner}'s from now on; nobody's for null. */
    static void own(Entity companion, @Nullable UUID owner) {
        if (owner == null) OWNERS.remove(companion);
        else OWNERS.put(companion, owner);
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
