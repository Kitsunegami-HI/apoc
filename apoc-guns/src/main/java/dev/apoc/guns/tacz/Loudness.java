package dev.apoc.guns.tacz;

import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.RoundType;
import dev.apoc.lib.service.GunshotLoudness;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * How loud the shot each shooter has just fired is, as a share of an ordinary one (lib 1.21.0's {@link GunshotLoudness}):
 * what its round makes of {@link #KEY}, 1 for an ordinary round. Told by its bullets as they come into the world
 * ({@link GunEvents}), before TaCZ says the shot went off, and kept for the rest of that server tick: a shooter who has
 * fired nothing of TaCZ's in it is told 1. A shot of several bullets is one round; one out of the inventory is what was
 * taken. Forgotten when the server stops: in the next world, its ticks count from 0 again.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Loudness implements GunshotLoudness {
    /** The value special rounds change, among a gun's: how far a shot is heard, as a share of an ordinary one's. */
    public static final String KEY = "loudness";

    /** This tick's shots: the last one of each shooter. */
    private static final Map<UUID, Double> SHOTS = new ConcurrentHashMap<>();
    /** The server tick they are of. */
    private static volatile long tick = -1;

    /** {@code shooter} fires a bullet of {@code round} (empty for an ordinary one), in {@code ammo}. */
    static void fired(Entity shooter, Optional<RoundType> round, ResourceLocation ammo) {
        long now = now(shooter);
        if (now < 0) return;
        if (now != tick) {
            SHOTS.clear();
            tick = now;
        }
        SHOTS.put(shooter.getUUID(), round.map(type -> type.change(KEY, ammo, 1.0)).orElse(1.0));
    }

    @Override
    public double of(Entity shooter) {
        long now = now(shooter);
        return now >= 0 && now == tick ? SHOTS.getOrDefault(shooter.getUUID(), 1.0) : 1;
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        SHOTS.clear();
        tick = -1;
    }

    /** The server's tick; -1 off it. */
    private static long now(Entity shooter) {
        return shooter.level() instanceof ServerLevel level ? level.getServer().getTickCount() : -1;
    }
}
