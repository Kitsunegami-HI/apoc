package dev.apoc.trade.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.service.Treat;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-ark's {@link ArkQuery} as trade's GameTests need it, provided when apoc-ark is not there: no ark anywhere, but an
 * infirmary that works until a test {@link #disable}s it. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestArk implements ArkQuery {
    private static volatile boolean infirmaryDown;

    private TestArk() {}

    /** Not beside apoc-companion either, whose GameTests stand in for apoc-ark themselves (a dev run with both). */
    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_ark") && !ModList.get().isLoaded("apoc_companion")) ApocServices.provide(ArkQuery.KEY, new TestArk(), ApocTrade.MODID);
    }

    /** The infirmary is out of order while {@code down}. */
    static void disable(boolean down) {
        infirmaryDown = down;
    }

    @Override
    public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
        return module.equals(Treat.INFIRMARY) && !infirmaryDown;
    }

    @Override
    public Optional<RegionPos> arkRegion(MinecraftServer server) {
        return Optional.empty();
    }

    @Override
    public Optional<GlobalPos> anchorage(MinecraftServer server) {
        return Optional.empty();
    }

    @Override
    public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
        return Optional.empty();
    }
}
