package dev.apoc.raid.gametest;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * What the corpse GameTests switch on for a moment, as other mods would: cancelling deaths (as apoc-medical does when a
 * player only goes down), adding a drop of their own; and the corpse events posted.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class CorpseTestHooks {
    static boolean cancelDeaths;
    /** Another mod's drop: something no pool of loot has. */
    static final Item DROP = Items.SNIFFER_EGG;
    static boolean addDrop;
    private static @Nullable List<CorpseEvent> events;

    private CorpseTestHooks() {}

    static void record() {
        events = new ArrayList<>();
    }

    static List<CorpseEvent> stop() {
        List<CorpseEvent> out = events == null ? List.of() : events;
        events = null;
        return out;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void cancel(LivingDeathEvent event) {
        if (cancelDeaths) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void drop(LivingDropsEvent event) {
        if (addDrop) {
            event.getDrops().add(new ItemEntity(event.getEntity().level(), event.getEntity().getX(), event.getEntity().getY(),
                    event.getEntity().getZ(), new ItemStack(DROP)));
        }
    }

    // CorpseEvent is abstract: one listener per kind.
    @SubscribeEvent
    static void created(CorpseEvent.Created event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void looted(CorpseEvent.Looted event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void expired(CorpseEvent.Expired event) {
        if (events != null) events.add(event);
    }
}
