package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** The structures that change place, as raid's GameTests need them when there is no apoc-ark: at most one. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInMovingStructures implements MovingStructures {
    private static ServerLevel in;
    private static List<Standing> standing = List.of();

    private StandInMovingStructures() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_ark")) ApocServices.provide(MovingStructures.KEY, new StandInMovingStructures(), ApocRaid.MODID);
    }

    static void stand(ServerLevel level, BoundingBox box) {
        in = level;
        standing = List.of(new Standing(ApocRaid.id("gametest"), box, "gametest"));
    }

    static void clear() {
        in = null;
        standing = List.of();
    }

    @Override
    public List<Standing> standing(ServerLevel level) {
        return level == in ? standing : List.of();
    }
}
