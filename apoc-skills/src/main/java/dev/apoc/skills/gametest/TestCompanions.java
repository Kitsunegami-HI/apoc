package dev.apoc.skills.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.skills.ApocSkills;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** apoc-companion's {@link CompanionQuery} as the GameTests need it, provided when apoc-companion is not there: whom {@link #own} was said of is a companion. */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocSkills.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestCompanions implements CompanionQuery {
    private static final Map<UUID, UUID> OWNERS = new HashMap<>();
    static final Set<UUID> OFF_DUTY = new HashSet<>();

    private TestCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocSkills.MODID);
    }

    static void own(Entity companion, UUID owner) {
        OWNERS.put(companion.getUUID(), owner);
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        return OWNERS.entrySet().stream().filter(e -> e.getValue().equals(player)).map(Map.Entry::getKey).toList();
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return OWNERS.get(entity.getUUID());
    }

    @Override
    public boolean onDuty(UUID companion) {
        return !OFF_DUTY.contains(companion);
    }
}
