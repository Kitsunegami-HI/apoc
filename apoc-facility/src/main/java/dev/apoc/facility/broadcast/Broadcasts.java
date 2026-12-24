package dev.apoc.facility.broadcast;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The loudspeakers of the towns ({@link TownQuery}): a tune each day at its hour, and now and then, unasked, something nobody
 * can make out. The server says what and when, the same for everybody in the town and near it; each client plays it from the
 * poles round its player ({@code client.LoudspeakerSounds}). It is mood and nothing else: no mob hears it.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class Broadcasts {
    /** Ticks between two looks at the clock and the players. */
    private static final int EVERY = 10;
    /** What is sent begins so many ticks later: the clients have to read the file, and all their poles are to speak in turn. */
    static final int LEAD = 30;
    /** Of a longer leap of the clock (a night slept through, a command) nothing is made up for. */
    private static final int LEAP = 200;
    /** From how many chunks off a town is heard, and the steps in which one looks for it. */
    private static final int NEAR = 9, STEP = 3;

    /** What is said: one sort of thing, and which of its takes. */
    public record Choice(ResourceLocation kind, int take, Broadcast.Take what) {}

    private static final class Running {
        final TownQuery.Town town;
        final Choice choice;
        /** By the level's game time. */
        final long start;
        final Set<UUID> told = new HashSet<>();

        Running(TownQuery.Town town, Choice choice, long start) {
            this.town = town;
            this.choice = choice;
            this.start = start;
        }
    }

    /** What is known of a level: how late it was at the last look, and what is on the air. */
    private static final class Air {
        long last = Long.MIN_VALUE;
        final List<Running> on = new ArrayList<>();
    }

    private record Near(ResourceKey<Level> dimension, ChunkPos chunk, List<TownQuery.Town> towns) {}

    private static final BiConsumer<ServerPlayer, OnAir> WIRE = (player, told) -> {
        if (player.connection.hasChannel(OnAir.TYPE)) PacketDistributor.sendToPlayer(player, told);
    };
    private static final Map<ResourceKey<Level>, Air> AIR = new HashMap<>();
    private static final Map<UUID, Near> NEAR_BY = new HashMap<>();
    private static BiConsumer<ServerPlayer, OnAir> wire = WIRE;

    private Broadcasts() {}

    /** For the GameTests: everything goes to {@code listener} instead, and nothing is on the air; null to go back. */
    public static void setTestWire(@Nullable BiConsumer<ServerPlayer, OnAir> listener) {
        wire = listener == null ? WIRE : listener;
        AIR.clear();
        NEAR_BY.clear();
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % EVERY == 0) look(level, level.getDayTime(), level.players());
    }

    /** Looks at the clock, which says {@code now}, and has {@code players} hear what is said where they are. */
    public static void look(ServerLevel level, long now, List<ServerPlayer> players) {
        Air air = AIR.computeIfAbsent(level.dimension(), d -> new Air());
        long from = air.last, time = level.getGameTime();
        air.last = now;
        air.on.removeIf(r -> time - r.start >= r.choice.what.ticks());
        if (players.isEmpty()) return;
        Map<String, TownQuery.Town> towns = new LinkedHashMap<>();
        Map<String, List<ServerPlayer>> there = new HashMap<>();
        for (ServerPlayer player : players) for (TownQuery.Town town : near(level, player)) {
            // Who only watches hears it, but is nobody to say it to.
            if (!player.isSpectator()) towns.putIfAbsent(town.id(), town);
            there.computeIfAbsent(town.id(), id -> new ArrayList<>()).add(player);
        }
        if (FacilityConfig.loudspeakers() && from != Long.MIN_VALUE && now > from && now - from <= LEAP) {
            for (TownQuery.Town town : towns.values()) {
                if (air.on.stream().noneMatch(r -> r.town.id().equals(town.id()))) due(level.getSeed(), town.id(), FacilityConfig.loudspeakerDays(), from, now).ifPresent(choice -> start(level, town, choice));
            }
        }
        for (Running r : air.on) for (ServerPlayer player : there.getOrDefault(r.town.id(), List.of())) {
            if (r.told.add(player.getUUID())) wire.accept(player, new OnAir(r.choice.what.sound(), r.town.centre(), r.town.radius(), (int) (time - r.start), r.choice.what.ticks()));
        }
    }

    /** What the town is to hear between two times of its days, if anything: what comes at its hour before what comes unasked. */
    public static Optional<Choice> due(long seed, String town, double days, long from, long to) {
        List<Map.Entry<ResourceLocation, Broadcast>> kinds = kinds();
        for (Map.Entry<ResourceLocation, Broadcast> kind : kinds) {
            if (kind.getValue().daily().isEmpty()) continue;
            OptionalLong at = Airtimes.daily(kind.getValue().daily().get(), from, to);
            if (at.isPresent()) return Optional.of(choice(kind, Airtimes.dice(seed, town, at.getAsLong()).nextInt(kind.getValue().takes().size())));
        }
        OptionalLong at = Airtimes.unasked(seed, town, days, kinds.stream().flatMap(k -> k.getValue().daily().stream()).toList(), from, to);
        int all = kinds.stream().mapToInt(k -> k.getValue().weight()).sum();
        if (at.isEmpty() || all == 0) return Optional.empty();
        SplittableRandom dice = Airtimes.dice(seed, town, at.getAsLong());
        int pick = dice.nextInt(all);
        for (Map.Entry<ResourceLocation, Broadcast> kind : kinds) {
            pick -= kind.getValue().weight();
            if (pick < 0) return Optional.of(choice(kind, dice.nextInt(kind.getValue().takes().size())));
        }
        return Optional.empty();
    }

    /** All there are, in an order that does not change. */
    private static List<Map.Entry<ResourceLocation, Broadcast>> kinds() {
        return Broadcast.LOADER.entries().entrySet().stream().sorted(Comparator.comparing(Map.Entry::getKey)).toList();
    }

    private static Choice choice(Map.Entry<ResourceLocation, Broadcast> kind, int take) {
        return new Choice(kind.getKey(), take, kind.getValue().takes().get(take));
    }

    /** Has the town hear it, in place of what it hears now: those who are there are told at the next look. */
    public static void start(ServerLevel level, TownQuery.Town town, Choice choice) {
        List<Running> on = AIR.computeIfAbsent(level.dimension(), d -> new Air()).on;
        on.removeIf(r -> r.town.id().equals(town.id()));
        on.add(new Running(town, choice, level.getGameTime() + LEAD));
    }

    /** The towns {@code player} is in or near enough to hear, the one he is in first. */
    public static List<TownQuery.Town> near(ServerLevel level, ServerPlayer player) {
        ChunkPos here = player.chunkPosition();
        Near was = NEAR_BY.get(player.getUUID());
        if (was != null && was.dimension == level.dimension() && was.chunk.equals(here)) return was.towns;
        Map<String, TownQuery.Town> found = new LinkedHashMap<>();
        TownQuery.get().town(level, here).ifPresent(t -> found.put(t.id(), t));
        for (int dx = -NEAR; dx <= NEAR; dx += STEP) for (int dz = -NEAR; dz <= NEAR; dz += STEP) TownQuery.get().town(level, new ChunkPos(here.x + dx, here.z + dz)).ifPresent(t -> found.putIfAbsent(t.id(), t));
        List<TownQuery.Town> towns = List.copyOf(found.values());
        NEAR_BY.put(player.getUUID(), new Near(level.dimension(), here, towns));
        return towns;
    }

    /** His client knows nothing of it any more: he is told again. */
    private static void forget(UUID player) {
        NEAR_BY.remove(player);
        AIR.values().forEach(air -> air.on.forEach(r -> r.told.remove(player)));
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        AIR.clear();
        NEAR_BY.clear();
    }
}
