package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.mobs.ApocMobs;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-companion's {@link CompanionQuery} as mobs' GameTests need it, provided when apoc-companion is not there: an entity
 * {@link #hire} gave an owner is a companion taken on, until {@link #let}.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestCompanions implements CompanionQuery {
    private static final Map<UUID, UUID> OWNERS = new ConcurrentHashMap<>();

    private TestCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocMobs.MODID);
    }

    /** {@code companion} is {@code owner}'s from now on. */
    public static void hire(Entity companion, UUID owner) {
        OWNERS.put(companion.getUUID(), owner);
    }

    /** {@code companion} is nobody's again. */
    public static void let(Entity companion) {
        OWNERS.remove(companion.getUUID());
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        return OWNERS.entrySet().stream().filter(e -> e.getValue().equals(player)).map(Map.Entry::getKey).toList();
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return OWNERS.get(entity.getUUID());
    }
}
