package dev.apoc.guns.gametest;

import dev.apoc.guns.ApocGuns;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-companion's companions, as far as apoc-guns asks who owns one (lib's {@code CompanionQuery}), for the GameTests
 * (which run without it): a mob {@link #hire}d is a companion {@link #OWNER} owns. Only without apoc-companion; not in the
 * jar.
 */
@EventBusSubscriber(modid = ApocGuns.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestCompanions implements CompanionQuery {
    private static final String HIRED = "apoc_guns.gametest.hired";
    static final UUID OWNER = UUID.fromString("6b1e4c1a-6f7e-4d62-9d53-0c7a6f0d2a11");

    private TestCompanions() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_companion")) ApocServices.provide(CompanionQuery.KEY, new TestCompanions(), ApocGuns.MODID);
    }

    /** Makes {@code e} a companion someone owns. */
    static <T extends Entity> T hire(T e) {
        e.addTag(HIRED);
        return e;
    }

    @Override
    public List<UUID> companionsOf(UUID player) {
        return List.of();
    }

    @Override
    public @Nullable UUID ownerOf(Entity entity) {
        return entity.getTags().contains(HIRED) ? OWNER : null;
    }
}
