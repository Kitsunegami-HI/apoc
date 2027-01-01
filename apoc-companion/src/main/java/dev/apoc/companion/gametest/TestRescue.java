package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.RevivalFee;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * What a companion's rescue asks of the other mods (lib 1.27.0), for her GameTests (which run without them), each only
 * where its mod is not there; not in the jar. apoc-raid's region epochs ({@link #EPOCH}, one for everywhere: the map
 * refreshes when a test moves it on) its danger zone ({@link #DANGER}) and its corpses ({@link #LEFT}: what was left, for whom, where); apoc-ark's return
 * points ({@link #INFIRMARY}, {@link #ARRIVALS}, set by the tests; none otherwise); apoc-trade's revival fee ({@link #FEE}).
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestRescue {
    /** The region epoch everywhere; east of {@link #BORDER} (when set: an absolute x), another region's, {@code EPOCH + EAST}. */
    static volatile long EPOCH;
    static volatile @Nullable Integer BORDER;
    static volatile long EAST = 1000;
    /** The danger zone, in the overworld (lib 1.52.0); null for none. */
    static volatile @Nullable AABB DANGER;
    /** Where casualties and those coming home are brought aboard; null for none (the world's spawn then). */
    static volatile @Nullable GlobalPos INFIRMARY, ARRIVALS;
    /** The revival fee. */
    static volatile long FEE;

    /** A corpse left: whose, where, holding what. */
    record Left(UUID corpse, UUID owner, GlobalPos at, List<ItemStack> items) {}

    static final List<Left> LEFT = new CopyOnWriteArrayList<>();

    private TestRescue() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid")) {
            ApocServices.provide(RegionQuery.KEY, new Regions(), ApocCompanion.MODID);
            ApocServices.provide(CorpseQuery.KEY, new Corpses(), ApocCompanion.MODID);
        }
        if (!ModList.get().isLoaded("apoc_ark")) ApocServices.provide(ArkQuery.KEY, new Ark(), ApocCompanion.MODID);
        if (!ModList.get().isLoaded("apoc_trade")) ApocServices.provide(RevivalFee.KEY, payer -> FEE, ApocCompanion.MODID);
    }

    /** Nothing left, nowhere to be brought, no fee, the epoch where it was. */
    static void reset() {
        DANGER = null;
        BORDER = null;
        EAST = 1000;
        LEFT.clear();
        INFIRMARY = null;
        ARRIVALS = null;
        recoveryDeck = null;
        FEE = 0;
    }

    private static final class Regions implements RegionQuery {
        @Override
        public Info at(ServerLevel level, BlockPos pos) {
            return new Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, BORDER != null && pos.getX() >= BORDER ? EPOCH + EAST : EPOCH);
        }

        @Override
        public boolean risk(ServerLevel level, BlockPos pos) {
            return DANGER != null && level.dimension() == Level.OVERWORLD && DANGER.contains(Vec3.atCenterOf(pos));
        }
    }

    private static final class Corpses implements CorpseQuery {
        @Override
        public List<Corpse> lying(MinecraftServer server) {
            return List.of();
        }

        @Override
        public Optional<UUID> leave(LivingEntity body, UUID owner, List<ItemStack> items) {
            if (items.stream().allMatch(ItemStack::isEmpty)) return Optional.empty();
            UUID id = UUID.randomUUID();
            LEFT.add(new Left(id, owner, GlobalPos.of(body.level().dimension(), body.blockPosition()), items.stream().map(ItemStack::copy).toList()));
            return Optional.of(id);
        }
    }

    static volatile ServerLevel recoveryDeck;

    private static final class Ark implements ArkQuery {
        @Override public boolean aboard(Level level) { return level == recoveryDeck; }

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
            return returnPoint(player.server, reason);
        }

        @Override
        public Optional<GlobalPos> returnPoint(MinecraftServer server, Return reason) {
            return Optional.ofNullable(switch (reason) {
                case CASUALTY -> INFIRMARY;
                case EXTRACTED -> ARRIVALS;
                case INFECTED -> null;
            });
        }

        @Override
        public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
            return false;
        }
    }

    /** A floor of stone under {@code at} in {@code level}, with room over it, for one to be brought to. */
    static void floor(ServerLevel level, BlockPos at) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, -1, 3))) {
            level.setBlock(p, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(p.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(p.above(2), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
    }
}
