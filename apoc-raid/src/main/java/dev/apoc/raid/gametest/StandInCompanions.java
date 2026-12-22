package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.raid.ApocRaid;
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
 * apoc-companion's {@link CompanionQuery} (lib 1.24.0) as raid's GameTests need it, provided when apoc-companion is not
 * there: a player owns the companions {@link #give} gave him (by UUID; whatever is in the world by it), until {@link #clear}; they
 * are on duty until {@link #offDuty} (lib 1.25.0).
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInCompanions implements CompanionQuery {
    private static final Map<UUID, List<UUID>> OWNED = new ConcurrentHashMap<>();
    private static final java.util.Set<UUID> OFF_DUTY = ConcurrentHashMap.newKeySet();

    private StandInCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new StandInCompanions(), ApocRaid.MODID);
    }

    /** {@code player} owns {@code count} companions from now on. */
    static void give(UUID player, int count) {
        OWNED.put(player, java.util.stream.Stream.generate(UUID::randomUUID).limit(count).toList());
    }

    /** {@code player} owns those from now on. */
    static void give(UUID player, List<UUID> companions) {
        OWNED.put(player, List.copyOf(companions));
    }

    static void clear(UUID player) {
        List<UUID> had = OWNED.remove(player);
        if (had != null) had.forEach(OFF_DUTY::remove);
    }

    /** {@code count} of {@code player}'s companions go off duty: they take no place in his squad. */
    static void offDuty(UUID player, int count) {
        OWNED.getOrDefault(player, List.of()).stream().limit(count).forEach(OFF_DUTY::add);
    }

    @Override
    public boolean onDuty(UUID companion) {
        return !OFF_DUTY.contains(companion);
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        return OWNED.getOrDefault(player, List.of());
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return null;
    }
}
