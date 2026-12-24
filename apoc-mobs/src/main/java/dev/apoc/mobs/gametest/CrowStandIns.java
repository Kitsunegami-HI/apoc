package dev.apoc.mobs.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.lib.service.ServiceKey;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.mobs.ApocMobs;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** What the crows ask of modules that are not here: where the towns are, a safehouse, whether a level is the ark. Nothing of any of them, but while a test says so. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CrowStandIns {
    static volatile Predicate<ChunkPos> town = c -> false;
    /** The centre of the one town there is. */
    static volatile @Nullable ChunkPos centre;
    static volatile @Nullable SafehouseQuery.Safehouse safehouse;
    static volatile boolean aboard;
    /** Whether animals stay away: new land comes with cows, and a cow that walks past puts the crows up. */
    static volatile boolean quiet;

    private CrowStandIns() {}

    static void clear() {
        town = c -> false;
        centre = null;
        safehouse = null;
        aboard = false;
        quiet = false;
    }

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (quiet && e.getEntity() instanceof Animal && !e.getLevel().isClientSide()) e.setCanceled(true);
        });
        provide("apoc_city", TownQuery.KEY, new Towns());
        provide("apoc_facility", SafehouseQuery.KEY, new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel level) {
                Safehouse one = safehouse;
                return one == null ? List.of() : List.of(one);
            }

            @Override
            public boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by) {
                return false;
            }
        });
        provide("apoc_ark", ArkQuery.KEY, new ArkQuery() {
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

            @Override
            public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
                return false;
            }

            @Override
            public boolean aboard(Level level) {
                return aboard;
            }
        });
    }

    private static <T> void provide(String unless, ServiceKey<T> key, T impl) {
        // apoc-companion's tests run with this mod beside it, and have stand-ins of their own.
        if (!ModList.get().isLoaded(unless) && !ModList.get().isLoaded("apoc_companion")) ApocServices.provide(key, impl, ApocMobs.MODID);
    }

    private static final class Towns implements TownQuery {
        @Override
        public boolean isTown(ServerLevel level, ChunkPos chunk) {
            return town.test(chunk);
        }

        @Override
        public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
            return town.test(chunk);
        }

        @Override
        public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
            return centre == null || !town.test(chunk) ? Optional.empty() : Optional.of(new Town(centre, 120, Component.literal("gametest")));
        }

        @Override
        public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
            return Optional.empty();
        }

        @Override
        public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
            return List.of();
        }
    }
}
