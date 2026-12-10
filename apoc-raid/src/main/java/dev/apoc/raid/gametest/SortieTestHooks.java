package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.sortie.SortieSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * What the sortie and extraction GameTests listen to: sortie and noise events, the summaries sent, and a switch to refuse
 * one action.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class SortieTestHooks {
    private static @Nullable List<SortieEvent> events;
    private static @Nullable List<NoiseEvent> noises;
    /** Refuse this action for everyone, as apoc-medical refuses actions to the downed; null for none. */
    static @Nullable ResourceLocation refuse;

    /** Every summary sent while the GameTests run, and to whom: each test looks for its own players' only. */
    private static final List<Sent> SUMMARIES = new ArrayList<>();

    private record Sent(UUID player, SortieSummary summary) {}

    private SortieTestHooks() {}

    /** Players taken to have a client that shows summaries and says so ({@link #showsSummaries}). */
    private static final Set<UUID> SHOWING = ConcurrentHashMap.newKeySet();
    private static final Predicate<ServerPlayer> REAL_CLIENTS = SortieSummary.shownTo;

    /** Starts keeping the summaries sent, if not already: before anything a test looks for in {@link #summariesTo}. */
    static void keepSummaries() {
        SortieSummary.onSend = (player, summary) -> SUMMARIES.add(new Sent(player.getUUID(), summary));
        SortieSummary.shownTo = player -> SHOWING.contains(player.getUUID()) || REAL_CLIENTS.test(player);
    }

    /**
     * Takes {@code player} (and them respawned) to have a client that shows summaries and says when it has: the server
     * keeps a death's summary for them until it hears so. A test player otherwise has none.
     */
    static void showsSummaries(ServerPlayer player) {
        keepSummaries();
        SHOWING.add(player.getUUID());
    }

    /** The summaries sent to {@code player} so far, oldest first. */
    static List<SortieSummary> summariesTo(UUID player) {
        return SUMMARIES.stream().filter(s -> s.player().equals(player)).map(Sent::summary).toList();
    }

    static void record() {
        events = new ArrayList<>();
    }

    /** The events posted since {@link #record}; stops recording. */
    static List<SortieEvent> stop() {
        List<SortieEvent> out = events == null ? List.of() : events;
        events = null;
        return out;
    }

    static void recordNoise() {
        noises = new ArrayList<>();
    }

    static List<NoiseEvent> stopNoise() {
        List<NoiseEvent> out = noises == null ? List.of() : noises;
        noises = null;
        return out;
    }

    @SubscribeEvent
    static void onNoise(NoiseEvent event) {
        if (noises != null) noises.add(event);
    }

    @SubscribeEvent
    static void onAction(PlayerActionEvent event) {
        if (event.action().equals(refuse)) event.deny(Component.literal("refused by the GameTest rule"));
    }

    // The lib's SortieEvent is abstract, and the bus takes listeners for concrete events only.
    @SubscribeEvent
    static void onStart(SortieEvent.Start event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void onFail(SortieEvent.Fail event) {
        if (events != null) events.add(event);
    }
}
