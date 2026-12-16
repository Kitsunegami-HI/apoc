package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunshotLoudness;
import dev.apoc.raid.ApocRaid;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-guns' {@link GunshotLoudness} (lib 1.21.0) as raid's GameTests need it, provided when apoc-guns is not there: each
 * shooter's shots are as loud as {@link #set} last made them, everyone else's ordinary.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInLoudness implements GunshotLoudness {
    private static final Map<UUID, Double> SHARES = new ConcurrentHashMap<>();

    private StandInLoudness() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_guns")) ApocServices.provide(GunshotLoudness.KEY, new StandInLoudness(), ApocRaid.MODID);
    }

    /** {@code shooter}'s shots are {@code share} as loud as an ordinary one from now on. */
    static void set(Entity shooter, double share) {
        SHARES.put(shooter.getUUID(), share);
    }

    /** {@code shooter}'s shots are ordinary again. */
    static void clear(Entity shooter) {
        SHARES.remove(shooter.getUUID());
    }

    @Override
    public double of(Entity shooter) {
        return SHARES.getOrDefault(shooter.getUUID(), 1.0);
    }
}
