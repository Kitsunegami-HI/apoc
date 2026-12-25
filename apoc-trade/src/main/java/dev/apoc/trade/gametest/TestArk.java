package dev.apoc.trade.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.service.Treat;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-ark's {@link ArkQuery} as trade's GameTests need it, provided when apoc-ark is not there: an infirmary that works
 * until a test {@link #disable}s it, nowhere aboard but the dimension a test puts {@link #aboardIn} (lib 1.30.0), and
 * moored nowhere until a test {@link #moor}s it (lib 1.53.0). Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestArk implements ArkQuery {
    private static volatile boolean infirmaryDown;
    private static volatile @Nullable ResourceKey<Level> aboard;

    private static volatile @Nullable GlobalPos anchorage;
    private static volatile int radius;

    private TestArk() {}

    /** The ark hovers over {@code at}, its landing area {@code reach} blocks each way; nowhere for null. */
    public static void moor(@Nullable GlobalPos at, int reach) {
        anchorage = at;
        radius = reach;
        Places.forget();
    }

    /** Not beside apoc-companion either, whose GameTests stand in for apoc-ark themselves (a dev run with both). */
    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_ark") && !ModList.get().isLoaded("apoc_companion")) ApocServices.provide(ArkQuery.KEY, new TestArk(), ApocTrade.MODID);
    }

    /** The infirmary is out of order while {@code down}. */
    static void disable(boolean down) {
        infirmaryDown = down;
    }

    /** {@code dimension} is aboard the ark from now on; nowhere for null. */
    static void aboardIn(@Nullable ResourceKey<Level> dimension) {
        aboard = dimension;
    }

    @Override
    public boolean aboard(Level level) {
        return level.dimension().equals(aboard);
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
        return Optional.ofNullable(anchorage);
    }

    @Override
    public Optional<BoundingBox> landingArea(MinecraftServer server) {
        return anchorage(server).map(at -> new BoundingBox(at.pos().getX() - radius, -2032, at.pos().getZ() - radius, at.pos().getX() + radius, 2031, at.pos().getZ() + radius));
    }

    @Override
    public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
        return Optional.empty();
    }
}
