package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-companion's {@link CompanionQuery} as ark's GameTests need it, provided when apoc-companion is not there: who is
 * off duty by UUID, and which test entities act as hires. Ordinary pets answer for themselves as {@code OwnableEntity}.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInDuty implements CompanionQuery {
    private static final Set<UUID> OFF = ConcurrentHashMap.newKeySet();

    private static final java.util.Map<UUID, UUID> HIRES = new ConcurrentHashMap<>();

    static void hire(Entity member, @Nullable UUID owner) {
        if (owner == null) HIRES.remove(member.getUUID());
        else HIRES.put(member.getUUID(), owner);
    }

    private StandInDuty() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new StandInDuty(), ApocArk.MODID);
    }

    /** {@code companion} goes off duty, or back on. */
    static void offDuty(Entity companion, boolean off) {
        if (off) OFF.add(companion.getUUID());
        else OFF.remove(companion.getUUID());
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        return HIRES.entrySet().stream().filter(e -> player.equals(e.getValue())).map(java.util.Map.Entry::getKey).toList();
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return HIRES.get(entity.getUUID());
    }

    @Override
    public boolean onDuty(UUID companion) {
        return !OFF.contains(companion);
    }
}
