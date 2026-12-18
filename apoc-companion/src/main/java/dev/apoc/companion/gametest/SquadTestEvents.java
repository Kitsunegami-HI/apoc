package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.squad.SquadEvent;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * What the squad GameTests listen with: every {@link SquadEvent}, kept by leader; and a rule that refuses the squad's
 * actions and the integrated screen's to a player bearing {@link #REFUSE}, as apoc-medical refuses them to one who is down.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class SquadTestEvents {
    static final String REFUSE = "apoc_companion.gametest.refuse";
    private static final Map<UUID, List<SquadEvent>> SEEN = new ConcurrentHashMap<>();

    private SquadTestEvents() {}

    /** The events posted for {@code leader} since the last call. */
    static List<SquadEvent> take(UUID leader) {
        List<SquadEvent> seen = SEEN.remove(leader);
        return seen != null ? seen : List.of();
    }

    private static void note(SquadEvent event) {
        SEEN.computeIfAbsent(event.leader().getUUID(), id -> new ArrayList<>()).add(event);
    }

    @SubscribeEvent
    static void ordered(SquadEvent.Ordered event) {
        note(event);
    }

    @SubscribeEvent
    static void engaged(SquadEvent.Engaged event) {
        note(event);
    }

    @SubscribeEvent
    static void selected(SquadEvent.Selected event) {
        note(event);
    }

    @SubscribeEvent
    static void pinged(SquadEvent.Pinged event) {
        note(event);
    }

    @SubscribeEvent
    static void refuse(PlayerActionEvent event) {
        boolean ours = event.action().equals(Squads.PING) || event.action().equals(Squads.ORDER)
                || event.action().getNamespace().equals(dev.apoc.companion.ApocCompanion.MODID) && event.action().getPath().startsWith("hub/");
        if (event.player().getTags().contains(REFUSE) && ours) event.deny(Component.literal("refused by the GameTest rule"));
    }
}
