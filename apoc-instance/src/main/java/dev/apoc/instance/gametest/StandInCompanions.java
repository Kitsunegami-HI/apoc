package dev.apoc.instance.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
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

/** apoc-companion's {@link CompanionQuery} as the GameTests need it, when that is not there: whatever is in {@link #OWNERS} is somebody's. */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocInstance.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInCompanions implements CompanionQuery {
    /** Whose each companion is. */
    static final Map<UUID, UUID> OWNERS = new ConcurrentHashMap<>();

    private StandInCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new StandInCompanions(), ApocInstance.MODID);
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
