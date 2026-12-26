package dev.apoc.meme.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.meme.ApocMeme;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** Use an owned wolf in the standalone GameTests. Excluded from the jar. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = ApocMeme.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestCompanions implements CompanionQuery {
    @SubscribeEvent
    static void register(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion") && !ModList.get().isLoaded("apoc_medical"))
            ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocMeme.MODID);
    }

    @Override public List<UUID> companionsOf(UUID player) { return List.of(); }

    @Override public UUID ownerOf(Entity entity) {
        return entity instanceof OwnableEntity owned ? owned.getOwnerUUID() : null;
    }
}
