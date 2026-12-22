package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-raid's {@link CorpseQuery} as trade's GameTests and pictures need it, provided when apoc-raid is not there: that
 * there are corpses at all, which merchants insure things for; none lies anywhere. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestCorpses {
    private TestCorpses() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid") && !ModList.get().isLoaded("apoc_companion")) {
            ApocServices.provide(CorpseQuery.KEY, server -> List.of(), ApocTrade.MODID);
        }
    }
}
