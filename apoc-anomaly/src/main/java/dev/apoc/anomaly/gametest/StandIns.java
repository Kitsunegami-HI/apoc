package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.LockQuery;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * The services of other mods as the clouds' GameTests need them, provided when those are not there: where the ark is, what
 * is behind a lock, who has which companion. A test that says anything here takes it back, and is alone in its batch if it
 * would matter to others.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocAnomaly.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandIns {
    /** Whose companion, by companion. */
    static final Map<UUID, UUID> COMPANIONS = new ConcurrentHashMap<>();
    /** Those of them ordered to hold a place. */
    static final Set<UUID> HOLDING = ConcurrentHashMap.newKeySet();
    static volatile Predicate<BlockPos> locked = p -> false;
    static volatile @Nullable GlobalPos anchorage;
    static volatile boolean aboard;

    private StandIns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // Run beside apoc-companion, it is her tests' (dev.apoc.companion.gametest.CompatTests), which stand in for the same.
        if (ModList.get().isLoaded("apoc_companion")) return;
        if (!ModList.get().isLoaded("apoc_ark")) ApocServices.provide(ArkQuery.KEY, new Ark(), ApocAnomaly.MODID);
        if (!ModList.get().isLoaded("apoc_facility")) ApocServices.provide(LockQuery.KEY, (level, pos) -> locked.test(pos) ? Set.of(ApocAnomaly.id("a_lock")) : Set.of(), ApocAnomaly.MODID);
        ApocServices.provide(CompanionQuery.KEY, new Companions(), ApocAnomaly.MODID);
    }

    private static final class Ark implements ArkQuery {
        @Override
        public Optional<RegionPos> arkRegion(MinecraftServer server) {
            return Optional.empty();
        }

        @Override
        public Optional<GlobalPos> anchorage(MinecraftServer server) {
            return Optional.ofNullable(anchorage);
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
    }

    private static final class Companions implements CompanionQuery {
        @Override
        public List<UUID> companionsOf(UUID player) {
            return COMPANIONS.entrySet().stream().filter(e -> e.getValue().equals(player)).map(Map.Entry::getKey).toList();
        }

        @Override
        public @Nullable UUID ownerOf(Entity entity) {
            return COMPANIONS.get(entity.getUUID());
        }

        @Override
        public boolean follows(UUID companion) {
            return !HOLDING.contains(companion);
        }
    }
}
