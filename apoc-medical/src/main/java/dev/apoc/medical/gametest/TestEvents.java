package dev.apoc.medical.gametest;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.medical.ApocMedical;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the GameTests listen for: the downed events apoc-medical posts, by player. */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class TestEvents {
    private static final Map<UUID, List<String>> SEEN = new ConcurrentHashMap<>();

    private TestEvents() {}

    @SubscribeEvent
    static void down(DownedEvent.Down event) {
        note(event, "down");
    }

    @SubscribeEvent
    static void revive(DownedEvent.Revive event) {
        note(event, "revive");
    }

    @SubscribeEvent
    static void die(DownedEvent.Die event) {
        note(event, "die");
    }

    /** The downed events posted for {@code entity}, oldest first: "down", "revive", "die". */
    static List<String> seen(Entity entity) {
        return SEEN.getOrDefault(entity.getUUID(), List.of());
    }

    private static void note(DownedEvent event, String what) {
        SEEN.computeIfAbsent(event.entity().getUUID(), id -> new ArrayList<>()).add(what);
    }
}
