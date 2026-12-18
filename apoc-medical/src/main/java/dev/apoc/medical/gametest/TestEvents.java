package dev.apoc.medical.gametest;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** What the GameTests listen for: the downed events apoc-medical posts, and how each player died, by player. */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class TestEvents {
    private static final Map<UUID, List<String>> SEEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Death> DEATHS = new ConcurrentHashMap<>();

    /**
     * A player's death as it went ahead.
     *
     * @param message the death message's translation key, from the combat record at that moment
     * @param killer  the entity the killing damage is credited to
     */
    record Death(String message, @Nullable Entity killer) {}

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

    /**
     * One with this tag is held instead of dying (lib 1.27.0), as apoc-companion holds a hired companion: all but
     * {@code /kill}. Tests that use it take it off before they end.
     */
    static final String HELD = "apoc_medical.gametest.held";

    /** Who the last revival of each was credited to, by entity; absent for none, and for one on its own. */
    private static final Map<UUID, Entity> REVIVED_BY = new ConcurrentHashMap<>();

    /** How many times each was about to die for good ({@link DownedEvent.Dying}), by entity; kept apart from {@link #seen}. */
    private static final Map<UUID, Integer> DYING = new ConcurrentHashMap<>();

    @SubscribeEvent
    static void dying(DownedEvent.Dying event) {
        DYING.merge(event.entity().getUUID(), 1, Integer::sum);
        if (event.entity().getTags().contains(HELD) && !event.cause().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void revivedBy(DownedEvent.Revive event) {
        if (event.rescuer() != null) REVIVED_BY.put(event.entity().getUUID(), event.rescuer());
        else REVIVED_BY.remove(event.entity().getUUID());
    }

    /** How many times {@code entity} was about to die for good. */
    static int dying(Entity entity) {
        return DYING.getOrDefault(entity.getUUID(), 0);
    }

    /** Who got {@code entity} up last, if anyone did (not on its own). */
    static @Nullable Entity revivedBy(Entity entity) {
        return REVIVED_BY.get(entity.getUUID());
    }

    /** A player with this tag is kept alive at 3 health when they die, as some mods' own totems do. */
    static final String OVERTURN = "apoc_medical.gametest.overturn";

    /** Stands in for a mod that cancels a death and writes health back (Born in Chaos's death totem, #7). */
    @SubscribeEvent
    static void overturn(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getTags().contains(OVERTURN)) {
            event.setCanceled(true);
            player.setHealth(3);
        }
    }

    /** Deaths nobody cancelled, of players and of non-players with a body. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void died(LivingDeathEvent event) {
        LivingEntity player = event.getEntity();
        if (player.level().isClientSide || !Bodies.has(player)) return;
        Component message = player.getCombatTracker().getDeathMessage();
        String key = message.getContents() instanceof TranslatableContents t ? t.getKey() : message.getString();
        DEATHS.put(player.getUUID(), new Death(key, event.getSource().getEntity()));
    }

    /** The downed events posted for {@code entity}, oldest first: "down", "revive", "die". */
    static List<String> seen(Entity entity) {
        return SEEN.getOrDefault(entity.getUUID(), List.of());
    }

    /** How {@code entity} died, or null if it has not. */
    static @Nullable Death death(Entity entity) {
        return DEATHS.get(entity.getUUID());
    }

    private static void note(DownedEvent event, String what) {
        SEEN.computeIfAbsent(event.entity().getUUID(), id -> new ArrayList<>()).add(what);
    }
}
