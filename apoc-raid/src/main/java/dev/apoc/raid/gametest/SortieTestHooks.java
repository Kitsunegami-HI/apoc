package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the sortie and extraction GameTests listen to: sortie and noise events, and a switch to refuse one action. */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class SortieTestHooks {
    private static @Nullable List<SortieEvent> events;
    private static @Nullable List<NoiseEvent> noises;
    /** Refuse this action for everyone, as apoc-medical refuses actions to the downed; null for none. */
    static @Nullable ResourceLocation refuse;

    private SortieTestHooks() {}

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
